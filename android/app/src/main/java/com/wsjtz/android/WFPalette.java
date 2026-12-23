package com.wsjtz.android;

import java.util.ArrayList;
import java.util.List;

/**
 * A waterfall colour gradient: an ordered list of RGB control points,
 * interpolated to 256 steps -- same shape and algorithm as the real app's
 * {@code WFPalette::interpolate()} (control points are evenly spaced across
 * the 256-step gradient, linearly interpolated between consecutive ones).
 * Pure logic, no Android dependency, so it's plain-JUnit testable.
 */
final class WFPalette {
    static final int STEPS = 256;

    /** One control point: packed 0xRRGGBB, matching the colour ints this class hands to the LUT consumer. */
    private final List<Integer> points;

    WFPalette(List<Integer> points) {
        this.points = new ArrayList<>(points);
    }

    List<Integer> points() {
        return new ArrayList<>(points);
    }

    /** Parses the real app's ".pal" format: up to 256 lines of "r;g;b" (whitespace around each number is ignored). */
    static WFPalette parse(String palText) {
        List<Integer> parsed = new ArrayList<>();
        for (String line : palText.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] parts = trimmed.split(";");
            if (parts.length != 3) {
                continue;
            }
            int r = Integer.parseInt(parts[0].trim());
            int g = Integer.parseInt(parts[1].trim());
            int b = Integer.parseInt(parts[2].trim());
            parsed.add((r << 16) | (g << 8) | b);
        }
        return new WFPalette(makeValid(parsed));
    }

    private static List<Integer> makeValid(List<Integer> colours) {
        List<Integer> result = new ArrayList<>(colours);
        if (result.size() < 2) {
            result.add(0, 0x000000);
        }
        if (result.size() == 1) {
            result.add(0xFFFFFF);
        }
        return result;
    }

    /**
     * 256-entry lookup table, 0xRRGGBB per step, same linear-interpolation-
     * between-evenly-spaced-control-points algorithm as the real app.
     */
    int[] interpolate() {
        List<Integer> colours = makeValid(points);
        int[] result = new int[STEPS];
        double interval = (double) STEPS / (colours.size() - 1);

        for (int i = 0; i < STEPS; i++) {
            int prior = (int) (i / interval);
            if (prior >= colours.size() - 1) {
                prior = colours.size() - 2;
            }
            int next = prior + 1;
            if (next >= colours.size()) {
                next = colours.size() - 1;
            }

            double increment = i - interval * prior;
            int priorColour = colours.get(prior);
            int nextColour = colours.get(next);
            int r = channel(priorColour, nextColour, 16, increment, interval);
            int g = channel(priorColour, nextColour, 8, increment, interval);
            int b = channel(priorColour, nextColour, 0, increment, interval);
            result[i] = (r << 16) | (g << 8) | b;
        }
        return result;
    }

    private static int channel(int priorColour, int nextColour, int shift, double increment, double interval) {
        int priorValue = (priorColour >> shift) & 0xFF;
        int nextValue = (nextColour >> shift) & 0xFF;
        double value = priorValue + (increment * (nextValue - priorValue)) / interval;
        return Math.max(0, Math.min(255, (int) Math.round(value)));
    }

    /** Serializes back to the real app's ".pal" text format, one "r;g;b" per line. */
    String toPalText() {
        StringBuilder sb = new StringBuilder();
        for (int colour : points) {
            sb.append((colour >> 16) & 0xFF).append(';')
                    .append((colour >> 8) & 0xFF).append(';')
                    .append(colour & 0xFF).append('\n');
        }
        return sb.toString();
    }
}
