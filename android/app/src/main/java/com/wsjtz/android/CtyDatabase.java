package com.wsjtz.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * AD1C's cty.dat (bundled as an Android asset, same file the real app ships
 * under its data directory) -- DXCC entity name + primary prefix per
 * callsign, backing Settings/General's "Show DXCC, grid, and worked-before
 * status" and "Show principal prefix instead of country name" (real app:
 * logbook/AD1CCty.cpp), plus continent/CQ zone/ITU zone backing the main
 * screen's Filtering tab (New/New-on-band/Continents criteria). Lat-lon/
 * WAE/UTC-offset overrides are parsed out but not kept -- this port has no
 * feature that uses them yet.
 */
final class CtyDatabase {
    static final class Record {
        final String entityName;
        final String primaryPrefix;
        final String continent;
        final int cqZone;
        final int ituZone;

        Record(String entityName, String primaryPrefix, String continent, int cqZone, int ituZone) {
            this.entityName = entityName;
            this.primaryPrefix = primaryPrefix;
            this.continent = continent;
            this.cqZone = cqZone;
            this.ituZone = ituZone;
        }
    }

    private static final class Entity {
        final String name;
        final String primaryPrefix;
        final String continent;
        final int cqZone;
        final int ituZone;

        Entity(String name, String primaryPrefix, String continent, int cqZone, int ituZone) {
            this.name = name;
            this.primaryPrefix = primaryPrefix;
            this.continent = continent;
            this.cqZone = cqZone;
            this.ituZone = ituZone;
        }
    }

    private static final class Prefix {
        final Entity entity;
        final boolean exact;

        Prefix(Entity entity, boolean exact) {
            this.entity = entity;
            this.exact = exact;
        }
    }

    // Suffixes that are often used and should not be interpreted as a DXCC
    // entity prefix used as a suffix (Radio::effective_prefix's non_prefix_suffix).
    private static final Pattern NON_PREFIX_SUFFIX =
            Pattern.compile("\\A([0-9AMPQR]|QRP|F[DF]|[AM]M|L[HT]|LGT)\\z");
    // Strip an override suffix like (37)[48]{EU}<1.0/2.0>~5.0~ off a raw prefix token.
    private static final Pattern OVERRIDE_SUFFIX = Pattern.compile("[({\\[<~].*$");

    private final Map<String, Prefix> prefixes = new HashMap<>();
    private final Map<String, Entity> entitiesByPrimaryPrefix = new HashMap<>();

    private static volatile CtyDatabase instance;

    static CtyDatabase get(Context context) {
        CtyDatabase result = instance;
        if (result == null) {
            synchronized (CtyDatabase.class) {
                result = instance;
                if (result == null) {
                    instance = result = new CtyDatabase(context.getApplicationContext());
                }
            }
        }
        return result;
    }

    /** Settings/Colors' "Download Latest CTY.dat" writes here -- real app: Configuration's dataPath/cty.dat. */
    private static File downloadedFile(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "cty.dat");
    }

    private CtyDatabase(Context context) {
        File downloaded = downloadedFile(context);
        try (InputStream in = downloaded.exists() ? new FileInputStream(downloaded) : context.getAssets().open("cty.dat")) {
            load(in);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load cty.dat", e);
        }
    }

    /** Settings/Colors' "CTY File Version" label -- real app: AD1CCty::reload's lookup("VERSION").entity_name. */
    String version() {
        String name = lookup("VERSION").entityName;
        return name.isEmpty() ? "Unknown" : name;
    }

    /**
     * Settings/Colors' "Download Latest CTY.dat" button -- real app downloads the same
     * AD1C bigcty file from http://www.country-files.com/bigcty/cty.dat (Configuration.cpp's
     * on_CTY_download_button_clicked), overwriting its local copy. Runs on a background thread;
     * callbacks run on the main thread. On success, the in-memory singleton is dropped so the
     * next {@link #get} re-parses the freshly downloaded file.
     *
     * <p>Uses https (the site serves the identical file over TLS) rather than the real app's
     * plain http URL: Android blocks cleartext HTTP by default since API 28, and this port's
     * targetSdk is well past that.
     */
    static void downloadLatest(Context context, Runnable onSuccess, java.util.function.Consumer<String> onError) {
        Context appContext = context.getApplicationContext();
        Handler mainHandler = new Handler(Looper.getMainLooper());
        Executors.newSingleThreadExecutor().execute(() -> {
            File target = downloadedFile(appContext);
            File tempFile = new File(appContext.getFilesDir(), "cty.dat.tmp");
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL("https://www.country-files.com/bigcty/cty.dat").openConnection();
                connection.setConnectTimeout(15_000);
                connection.setReadTimeout(15_000);
                int status = connection.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IOException("HTTP " + status);
                }
                try (InputStream in = connection.getInputStream();
                     OutputStream out = new FileOutputStream(tempFile)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) >= 0) {
                        out.write(buffer, 0, read);
                    }
                }
                // Parse before replacing the live file, so a corrupt download never clobbers a working one.
                try (InputStream verify = new FileInputStream(tempFile)) {
                    new CtyDatabase(verify);
                }
                if (!tempFile.renameTo(target)) {
                    throw new IOException("Could not replace " + target);
                }
                synchronized (CtyDatabase.class) {
                    instance = null;
                }
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                tempFile.delete();
                mainHandler.post(() -> onError.accept(String.valueOf(e.getMessage())));
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    /** For plain-JVM unit tests: parses any cty.dat-formatted stream without needing an Android Context. */
    CtyDatabase(InputStream in) throws IOException {
        load(in);
    }

    private void load(InputStream in) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String entityLine;
        while ((entityLine = reader.readLine()) != null) {
            if (entityLine.trim().isEmpty()) {
                continue;
            }
            String[] parts = entityLine.split(":", -1);
            if (parts.length < 8) {
                continue;
            }
            String name = parts[0].trim();
            String primaryPrefix = parts[7].trim();
            if (primaryPrefix.startsWith("*")) {
                primaryPrefix = primaryPrefix.substring(1);
            }
            int cqZone = parseIntOrZero(parts[1]);
            int ituZone = parseIntOrZero(parts[2]);
            String continent = parts[3].trim();
            Entity entity = new Entity(name, primaryPrefix, continent, cqZone, ituZone);
            // First entity wins a primary-prefix collision, matching the real
            // app's hashed_unique index (duplicate emplace is a no-op there).
            entitiesByPrimaryPrefix.putIfAbsent(primaryPrefix, entity);

            StringBuilder detail = new StringBuilder();
            String line;
            do {
                line = reader.readLine();
                if (line == null) {
                    break;
                }
                detail.append(line);
            } while (!detail.toString().trim().endsWith(";"));

            String body = detail.toString().trim();
            if (body.endsWith(";")) {
                body = body.substring(0, body.length() - 1);
            }
            for (String token : body.split(",")) {
                String raw = token.trim();
                if (raw.isEmpty()) {
                    continue;
                }
                boolean exact = raw.startsWith("=");
                if (exact) {
                    raw = raw.substring(1);
                }
                String key = OVERRIDE_SUFFIX.matcher(raw).replaceAll("");
                if (key.isEmpty()) {
                    continue;
                }
                prefixes.putIfAbsent(key, new Prefix(entity, exact));
            }
        }
    }

    /** Radio::effective_prefix: strips a /suffix (or keeps only a /prefix override) from a compound callsign. */
    private static String effectivePrefix(String callsign) {
        int slashPos = callsign.indexOf('/');
        if (slashPos < 0) {
            return callsign.toUpperCase(Locale.US);
        }
        int rightSize = callsign.length() - slashPos - 1;
        String prefix;
        if (rightSize >= slashPos) {
            prefix = callsign.substring(0, slashPos);
        } else {
            prefix = callsign.substring(slashPos + 1);
            if (NON_PREFIX_SUFFIX.matcher(prefix).matches()) {
                prefix = callsign.substring(0, slashPos);
            }
        }
        return prefix.toUpperCase(Locale.US);
    }

    /** AD1CCty::lookup: longest-prefix match with exact-call overrides; empty Record if nothing matches. */
    Record lookup(String call) {
        if (call == null || call.isEmpty()) {
            return new Record("", "", "", 0, 0);
        }
        String exactSearch = call.toUpperCase(Locale.US);
        if (exactSearch.endsWith("/MM") || exactSearch.endsWith("/AM")) {
            return new Record("", "", "", 0, 0);
        }
        String searchPrefix = effectivePrefix(exactSearch);
        if (!searchPrefix.equals(exactSearch)) {
            Prefix p = prefixes.get(exactSearch);
            if (p != null && p.exact) {
                return toRecord(resolveEntity(exactSearch, p));
            }
        }
        while (!searchPrefix.isEmpty()) {
            Prefix p = prefixes.get(searchPrefix);
            if (p != null && (!p.exact || exactSearch.length() == searchPrefix.length())) {
                return toRecord(resolveEntity(exactSearch, p));
            }
            searchPrefix = searchPrefix.substring(0, searchPrefix.length() - 1);
        }
        return new Record("", "", "", 0, 0);
    }

    /** AD1CCty::impl::lookup_entity: KG4 2x1/2x3 calls are mainland US, not Guantanamo Bay. */
    private Entity resolveEntity(String call, Prefix p) {
        if (call.startsWith("KG4") && call.length() != 5 && call.length() != 3) {
            Entity us = entitiesByPrimaryPrefix.get("K");
            if (us != null) {
                return us;
            }
        }
        return p.entity;
    }

    private static Record toRecord(Entity e) {
        return new Record(e.name, e.primaryPrefix, e.continent, e.cqZone, e.ituZone);
    }

    private static int parseIntOrZero(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
