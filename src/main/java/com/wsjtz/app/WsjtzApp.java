package com.wsjtz.app;

import java.nio.file.Path;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

/**
 * Entry point for the live Band Activity app: watches for zbitxd's
 * per-slot FT8/FT4 WAV dumps (see {@link SlotWavWatcher}), decodes them
 * with this project's own Java engine, and either shows them in a
 * window styled after the real WSJT-Z "Band Activity" pane ({@link
 * BandActivityPanel}) and/or feeds them back into zbitxd as a second
 * opinion alongside its own native decoder and the existing {@code
 * jt9_bridge.py} (see {@link ZbitxdFeeder}) -- not a replacement for
 * either, see this phase's plan for why.
 *
 * <p>Usage: {@code wsjtzui [--headless] [--feed-zbitxd]
 * [--watch-dir PATH] [--zbitxd-host HOST] [--zbitxd-port PORT]}
 */
public final class WsjtzApp {
    private WsjtzApp() {}

    public static void main(String[] args) throws InterruptedException {
        boolean headless = false;
        boolean feedZbitxd = false;
        Path watchDir = Path.of("/tmp");
        String zbitxdHost = "127.0.0.1";
        int zbitxdPort = 8081;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--headless":
                    headless = true;
                    break;
                case "--feed-zbitxd":
                    feedZbitxd = true;
                    break;
                case "--watch-dir":
                    watchDir = Path.of(args[++i]);
                    break;
                case "--zbitxd-host":
                    zbitxdHost = args[++i];
                    break;
                case "--zbitxd-port":
                    zbitxdPort = Integer.parseInt(args[++i]);
                    break;
                default:
                    System.err.println("Unknown argument: " + args[i]);
                    printUsageAndExit();
            }
        }

        if (headless && !feedZbitxd) {
            System.err.println("--headless with no --feed-zbitxd has nowhere to send decodes");
            printUsageAndExit();
        }

        BandActivityPanel panel = headless ? null : new BandActivityPanel();
        ZbitxdFeeder feeder = feedZbitxd ? new ZbitxdFeeder(zbitxdHost, zbitxdPort) : null;

        ZbitxdFeeder finalFeeder = feeder;
        String finalZbitxdHost = zbitxdHost;
        int finalZbitxdPort = zbitxdPort;
        SlotWavWatcher watcher = new SlotWavWatcher(watchDir, decode -> {
            System.out.printf(
                    "%s %4.0f %5.1f %5.0f ~  %s%n",
                    decode.hhmmss, decode.snrDb, decode.dtSeconds, decode.freqHz, decode.message);
            if (panel != null) {
                panel.append(decode);
            }
            if (finalFeeder != null) {
                String message = String.format(
                        "%s %.1f %.0f %.0f ~ %s",
                        decode.hhmmss, decode.dtSeconds, decode.snrDb, decode.freqHz, decode.message);
                if (!finalFeeder.send(message)) {
                    System.err.println(
                            "wsjtzui: couldn't reach zbitxd at " + finalZbitxdHost + ":" + finalZbitxdPort);
                }
            }
        });

        if (panel != null) {
            SwingUtilities.invokeLater(() -> showWindow(panel));
        }

        watcher.run(500);
    }

    private static void showWindow(BandActivityPanel panel) {
        JFrame frame = new JFrame("WSJT-Z (Java port) — Band Activity");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setContentPane(panel);
        frame.setSize(700, 450);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private static void printUsageAndExit() {
        System.err.println(
                "Usage: wsjtzui [--headless] [--feed-zbitxd] [--watch-dir PATH]"
                        + " [--zbitxd-host HOST] [--zbitxd-port PORT]");
        System.exit(2);
    }
}
