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
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Settings/Colors' "Logbook of the World User Validation" -- backs the "LoTW User" highlight
 * checkbox. Real app: Network/LotWUsers.cpp. The CSV (no header, one record per line: callsign,
 * upload-date in yyyy-MM-dd, then an ignored time field) is fetched from a configurable URL
 * (default https://lotw.arrl.org/lotw-user-activity.csv) via Settings/Colors' "Fetch Now" button,
 * cached to this app's private storage, and parsed into an in-memory call -> last-upload-date
 * map; {@link #isRecentUser} answers "is this call's most recent LoTW upload within N days",
 * matching the real app's own age-constrained {@code LotWUsers::user}.
 */
final class LotwUsers {
    private static volatile LotwUsers instance;
    private final Map<String, Date> lastUploadByCall = new HashMap<>();
    private boolean loaded;

    static synchronized LotwUsers get(Context context) {
        if (instance == null) {
            instance = new LotwUsers();
            instance.loadFromDisk(context.getApplicationContext());
        }
        return instance;
    }

    private static File csvFile(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "lotw-user-activity.csv");
    }

    private void loadFromDisk(Context context) {
        File file = csvFile(context);
        if (!file.exists()) {
            return;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            parseInto(reader, lastUploadByCall);
            loaded = true;
        } catch (IOException ignored) {
            // Leave the map empty -- same as never having fetched.
        }
    }

    private static void parseInto(BufferedReader reader, Map<String, Date> out) throws IOException {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String line;
        while ((line = reader.readLine()) != null) {
            int firstComma = line.indexOf(',');
            if (firstComma < 0) {
                continue;
            }
            int secondComma = line.indexOf(',', firstComma + 1);
            String call = line.substring(0, firstComma).trim().toUpperCase(Locale.US);
            String dateStr = (secondComma < 0 ? line.substring(firstComma + 1) : line.substring(firstComma + 1, secondComma)).trim();
            if (call.isEmpty() || dateStr.isEmpty()) {
                continue;
            }
            try {
                out.put(call, dateFormat.parse(dateStr));
            } catch (ParseException ignored) {
                // Skip malformed rows rather than aborting the whole file.
            }
        }
    }

    /** Settings/Colors' "LoTW User" checkbox condition: uploaded within {@code ageConstraintDays} of today. */
    boolean isRecentUser(String call, int ageConstraintDays) {
        if (!loaded || call == null || call.isEmpty()) {
            return false;
        }
        Date lastUpload = lastUploadByCall.get(call.toUpperCase(Locale.US));
        if (lastUpload == null) {
            return false;
        }
        long days = TimeUnit.MILLISECONDS.toDays(new Date().getTime() - lastUpload.getTime());
        return days <= ageConstraintDays;
    }

    boolean hasData() {
        return loaded;
    }

    int userCount() {
        return lastUploadByCall.size();
    }

    /** Settings/Colors' "Fetch Now" button -- downloads the CSV and reloads the in-memory map. Callbacks run on the main thread. */
    static void fetchNow(Context context, String url, Runnable onSuccess, java.util.function.Consumer<String> onError) {
        Context appContext = context.getApplicationContext();
        Handler mainHandler = new Handler(Looper.getMainLooper());
        Executors.newSingleThreadExecutor().execute(() -> {
            File target = csvFile(appContext);
            File tempFile = new File(appContext.getFilesDir(), "lotw-user-activity.csv.tmp");
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(20_000);
                connection.setReadTimeout(20_000);
                int status = connection.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IOException("HTTP " + status);
                }
                Map<String, Date> parsed = new HashMap<>();
                try (InputStream in = connection.getInputStream();
                     OutputStream out = new FileOutputStream(tempFile)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) >= 0) {
                        out.write(buffer, 0, read);
                    }
                }
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(tempFile), StandardCharsets.UTF_8))) {
                    parseInto(reader, parsed);
                }
                if (parsed.isEmpty()) {
                    throw new IOException("No valid records found in downloaded file");
                }
                if (!tempFile.renameTo(target)) {
                    throw new IOException("Could not replace " + target);
                }
                synchronized (LotwUsers.class) {
                    LotwUsers fresh = get(appContext);
                    fresh.lastUploadByCall.clear();
                    fresh.lastUploadByCall.putAll(parsed);
                    fresh.loaded = true;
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
}
