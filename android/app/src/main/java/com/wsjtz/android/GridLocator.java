package com.wsjtz.android;

import java.util.regex.Pattern;

/**
 * Maidenhead grid locator -> lat/lon, plus great-circle distance/bearing
 * between two locators. Backs Settings > General > "Display distance in
 * miles" (real app: Configuration::showDistance()/showBearing()/miles(),
 * computed via azdist() in mainwindow.cpp against the station's own grid).
 */
final class GridLocator {
    private GridLocator() {}

    private static final Pattern GRID_4 = Pattern.compile("^[A-Ra-r]{2}[0-9]{2}$");
    private static final Pattern GRID_6 = Pattern.compile("^[A-Ra-r]{2}[0-9]{2}[A-Xa-x]{2}$");
    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final double KM_PER_MILE = 1.609344;

    /** Center point of the grid square, in degrees, or null if not a valid 4- or 6-char locator. */
    static double[] toLatLon(String grid) {
        if (grid == null) {
            return null;
        }
        boolean six = GRID_6.matcher(grid).matches();
        if (!six && !GRID_4.matcher(grid).matches()) {
            return null;
        }
        String g = grid.toUpperCase(java.util.Locale.ROOT);
        double lon = (g.charAt(0) - 'A') * 20.0 - 180.0;
        double lat = (g.charAt(1) - 'A') * 10.0 - 90.0;
        lon += (g.charAt(2) - '0') * 2.0;
        lat += (g.charAt(3) - '0') * 1.0;
        if (six) {
            lon += (g.charAt(4) - 'A') * (2.0 / 24.0);
            lat += (g.charAt(5) - 'A') * (1.0 / 24.0);
            lon += 1.0 / 24.0;
            lat += 0.5 / 24.0;
        } else {
            lon += 1.0;
            lat += 0.5;
        }
        return new double[] {lat, lon};
    }

    /** Great-circle distance in km between two grid locators' centers, or null if either is invalid. */
    static Double distanceKm(String gridA, String gridB) {
        double[] a = toLatLon(gridA);
        double[] b = toLatLon(gridB);
        if (a == null || b == null) {
            return null;
        }
        double lat1 = Math.toRadians(a[0]);
        double lat2 = Math.toRadians(b[0]);
        double dLat = Math.toRadians(b[0] - a[0]);
        double dLon = Math.toRadians(b[1] - a[1]);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return EARTH_RADIUS_KM * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
    }

    /** Initial great-circle bearing in degrees (0-359) from gridA to gridB, or null if either is invalid. */
    static Double bearingDegrees(String gridA, String gridB) {
        double[] a = toLatLon(gridA);
        double[] b = toLatLon(gridB);
        if (a == null || b == null) {
            return null;
        }
        double lat1 = Math.toRadians(a[0]);
        double lat2 = Math.toRadians(b[0]);
        double dLon = Math.toRadians(b[1] - a[1]);
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        double bearing = Math.toDegrees(Math.atan2(y, x));
        return (bearing + 360.0) % 360.0;
    }

    /**
     * Real app's own format (mainwindow.cpp): "1234km", "1234mi", "1234km / 045°",
     * or "" if neither is enabled or the grid can't be resolved.
     */
    static String format(String myGrid, String theirGrid, boolean showDistance, boolean showBearing, boolean miles) {
        if (!showDistance && !showBearing) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (showDistance) {
            Double km = distanceKm(myGrid, theirGrid);
            if (km != null) {
                if (miles) {
                    sb.append(Math.round(km / KM_PER_MILE)).append("mi");
                } else {
                    sb.append(Math.round(km)).append("km");
                }
            }
        }
        if (showBearing) {
            Double bearing = bearingDegrees(myGrid, theirGrid);
            if (bearing != null) {
                if (sb.length() > 0) {
                    sb.append(" / ");
                }
                sb.append(Math.round(bearing)).append("\u00b0");
            }
        }
        return sb.toString();
    }
}
