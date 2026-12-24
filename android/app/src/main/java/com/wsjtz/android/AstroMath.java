package com.wsjtz.android;

/**
 * Sun/Moon position and EME Doppler-shift estimate for the Astro window. The real app's own
 * astrosub() (widgets/astro.cpp) calls into a JPL DE-ephemeris-backed Fortran routine this port
 * doesn't ship (no JPLEPH data file); this is a real, independent medium-precision ephemeris
 * instead -- Meeus' standard low-precision solar formula (good to about 0.01 degrees) and a
 * ~20-term truncated ELP2000 lunar series (good to a few arcminutes and a few hundred km in
 * distance) -- accurate enough for a real az/el/Doppler/delay display, just not bit-exact
 * against WSJT-Z's own JPL-ephemeris numbers.
 */
final class AstroMath {
    private AstroMath() {}

    private static final double EARTH_RADIUS_KM = 6378.137;
    private static final double LIGHT_SPEED_KM_S = 299792.458;

    static final class EquatorialPosition {
        final double raDeg;
        final double decDeg;
        final double distanceKm; // 0 for the Sun (not needed for az/el)

        EquatorialPosition(double raDeg, double decDeg, double distanceKm) {
            this.raDeg = raDeg;
            this.decDeg = decDeg;
            this.distanceKm = distanceKm;
        }
    }

    static final class HorizontalPosition {
        final double azimuthDeg;
        final double elevationDeg;

        HorizontalPosition(double azimuthDeg, double elevationDeg) {
            this.azimuthDeg = azimuthDeg;
            this.elevationDeg = elevationDeg;
        }
    }

    private static double julianDate(long utcMillis) {
        return utcMillis / 86400000.0 + 2440587.5;
    }

    private static double julianCenturies(long utcMillis) {
        return (julianDate(utcMillis) - 2451545.0) / 36525.0;
    }

    private static double sinDeg(double deg) { return Math.sin(Math.toRadians(deg)); }
    private static double cosDeg(double deg) { return Math.cos(Math.toRadians(deg)); }
    private static double tanDeg(double deg) { return Math.tan(Math.toRadians(deg)); }

    private static double normalizeDeg(double deg) {
        double d = deg % 360.0;
        return d < 0 ? d + 360.0 : d;
    }

    /** Meeus ch.25 low-precision solar position (apparent geocentric RA/Dec, true-of-date). */
    static EquatorialPosition sunPosition(long utcMillis) {
        double t = julianCenturies(utcMillis);
        double l0 = normalizeDeg(280.46646 + 36000.76983 * t + 0.0003032 * t * t);
        double m = normalizeDeg(357.52911 + 35999.05029 * t - 0.0001537 * t * t);
        double c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sinDeg(m)
                + (0.019993 - 0.000101 * t) * sinDeg(2 * m)
                + 0.000289 * sinDeg(3 * m);
        double trueLong = l0 + c;
        double omega = 125.04 - 1934.136 * t;
        double lambda = trueLong - 0.00569 - 0.00478 * sinDeg(omega);
        double epsilon0 = 23.439291 - 0.0130042 * t - 0.00000016 * t * t;
        double epsilon = epsilon0 + 0.00256 * cosDeg(omega);
        double ra = normalizeDeg(Math.toDegrees(Math.atan2(cosDeg(epsilon) * sinDeg(lambda), cosDeg(lambda))));
        double dec = Math.toDegrees(Math.asin(sinDeg(epsilon) * sinDeg(lambda)));
        return new EquatorialPosition(ra, dec, 0);
    }

    /** ~20-term truncated ELP2000 lunar position (the standard worked-example term set from Meeus ch.47). */
    static EquatorialPosition moonPosition(long utcMillis) {
        double t = julianCenturies(utcMillis);
        double lp = normalizeDeg(218.3164591 + 481267.88134236 * t - 0.0013268 * t * t);
        double d = normalizeDeg(297.8502042 + 445267.1115168 * t - 0.00163 * t * t);
        double m = normalizeDeg(357.5291092 + 35999.0502909 * t - 0.0001536 * t * t);
        double mp = normalizeDeg(134.9634114 + 477198.8676313 * t + 0.008997 * t * t);
        double f = normalizeDeg(93.2720993 + 483202.0175273 * t - 0.0034029 * t * t);

        double dl = 6.289 * sinDeg(mp) - 1.274 * sinDeg(2 * d - mp) + 0.658 * sinDeg(2 * d)
                - 0.186 * sinDeg(m) - 0.059 * sinDeg(2 * d - 2 * mp) - 0.057 * sinDeg(2 * d - m - mp)
                + 0.053 * sinDeg(2 * d + mp) + 0.046 * sinDeg(2 * d - m) + 0.041 * sinDeg(mp - m)
                - 0.035 * sinDeg(d) - 0.031 * sinDeg(mp + m) - 0.015 * sinDeg(2 * f - 2 * d)
                + 0.011 * sinDeg(mp - 4 * d);
        double db = 5.128 * sinDeg(f) + 0.281 * sinDeg(mp + f) + 0.278 * sinDeg(mp - f)
                + 0.173 * sinDeg(2 * d - f) + 0.055 * sinDeg(2 * d - mp - f) + 0.046 * sinDeg(2 * d - mp + f)
                + 0.033 * sinDeg(2 * d + f) + 0.017 * sinDeg(2 * d + mp - f);
        double dr = -20905 * cosDeg(mp) - 3699 * cosDeg(2 * d - mp) - 2956 * cosDeg(2 * d)
                - 570 * cosDeg(2 * mp) + 246 * cosDeg(2 * d - 2 * mp) - 205 * cosDeg(m - mp)
                - 171 * cosDeg(2 * d + mp) - 152 * cosDeg(2 * d + m - mp);

        double eclipticLon = lp + dl;
        double eclipticLat = db;
        double distanceKm = 385000.56 + dr;

        double epsilon = 23.439291; // mean obliquity is accurate enough for the Moon's few-arcmin precision here
        double ra = normalizeDeg(Math.toDegrees(Math.atan2(
                sinDeg(eclipticLon) * cosDeg(epsilon) - tanDeg(eclipticLat) * sinDeg(epsilon),
                cosDeg(eclipticLon))));
        double dec = Math.toDegrees(Math.asin(
                sinDeg(eclipticLat) * cosDeg(epsilon) + cosDeg(eclipticLat) * sinDeg(epsilon) * sinDeg(eclipticLon)));
        return new EquatorialPosition(ra, dec, distanceKm);
    }

    /** Greenwich Mean Sidereal Time, in degrees. */
    private static double gmstDeg(long utcMillis) {
        double jd = julianDate(utcMillis);
        double t = (jd - 2451545.0) / 36525.0;
        double gmst = 280.46061837 + 360.98564736629 * (jd - 2451545.0)
                + 0.000387933 * t * t - t * t * t / 38710000.0;
        return normalizeDeg(gmst);
    }

    /** Topocentric-ish alt/az: Local Sidereal Time hour angle against geocentric RA/Dec (parallax ignored -- negligible for the Sun, a reasonable simplification for the Moon's az/el to within about a degree). */
    static HorizontalPosition altAz(EquatorialPosition eq, double latDeg, double lonDeg, long utcMillis) {
        double lst = normalizeDeg(gmstDeg(utcMillis) + lonDeg);
        double hourAngle = normalizeDeg(lst - eq.raDeg);
        double alt = Math.toDegrees(Math.asin(sinDeg(latDeg) * sinDeg(eq.decDeg)
                + cosDeg(latDeg) * cosDeg(eq.decDeg) * cosDeg(hourAngle)));
        double azFromSouth = Math.toDegrees(Math.atan2(sinDeg(hourAngle),
                cosDeg(hourAngle) * sinDeg(latDeg) - tanDeg(eq.decDeg) * cosDeg(latDeg)));
        double az = normalizeDeg(azFromSouth + 180.0);
        return new HorizontalPosition(az, alt);
    }

    /** Observer's geocentric Cartesian position (km), via Local Sidereal Time as the observer's own right ascension. */
    private static double[] observerVector(double latDeg, double lonDeg, long utcMillis) {
        double lst = normalizeDeg(gmstDeg(utcMillis) + lonDeg);
        return new double[] {
                EARTH_RADIUS_KM * cosDeg(latDeg) * cosDeg(lst),
                EARTH_RADIUS_KM * cosDeg(latDeg) * sinDeg(lst),
                EARTH_RADIUS_KM * sinDeg(latDeg),
        };
    }

    private static double[] geocentricVector(EquatorialPosition eq) {
        return new double[] {
                eq.distanceKm * cosDeg(eq.decDeg) * cosDeg(eq.raDeg),
                eq.distanceKm * cosDeg(eq.decDeg) * sinDeg(eq.raDeg),
                eq.distanceKm * sinDeg(eq.decDeg),
        };
    }

    private static double topocentricDistanceKm(double latDeg, double lonDeg, long utcMillis) {
        double[] obs = observerVector(latDeg, lonDeg, utcMillis);
        double[] moon = geocentricVector(moonPosition(utcMillis));
        double dx = moon[0] - obs[0];
        double dy = moon[1] - obs[1];
        double dz = moon[2] - obs[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Real app's "SelfDop" field: the Doppler shift, in Hz at the given carrier frequency, of a
     * signal reflected off the Moon and heard back at the same site it was sent from (monostatic
     * self-echo) -- 2x the one-way shift from the site's own range-rate to the Moon, computed by
     * numerically differentiating topocentric range rather than the real app's analytic JPL-
     * ephemeris derivative.
     */
    static double selfEchoDopplerHz(double latDeg, double lonDeg, long utcMillis, double carrierHz) {
        double rangeRateKmPerSec = (topocentricDistanceKm(latDeg, lonDeg, utcMillis + 1000)
                - topocentricDistanceKm(latDeg, lonDeg, utcMillis)); // km per second (dt=1s)
        return -2.0 * rangeRateKmPerSec / LIGHT_SPEED_KM_S * carrierHz;
    }

    /**
     * Real app's "DxDop" field: the Doppler shift a DX station (at hisLat/hisLon) hears from a
     * signal this station sent, reflected off the Moon -- the sum of each site's own one-way
     * range-rate to the Moon.
     */
    static double twoWayDopplerHz(double myLatDeg, double myLonDeg, double hisLatDeg, double hisLonDeg,
                                  long utcMillis, double carrierHz) {
        double myRateKmPerSec = topocentricDistanceKm(myLatDeg, myLonDeg, utcMillis + 1000)
                - topocentricDistanceKm(myLatDeg, myLonDeg, utcMillis);
        double hisRateKmPerSec = topocentricDistanceKm(hisLatDeg, hisLonDeg, utcMillis + 1000)
                - topocentricDistanceKm(hisLatDeg, hisLonDeg, utcMillis);
        return -(myRateKmPerSec + hisRateKmPerSec) / LIGHT_SPEED_KM_S * carrierHz;
    }

    /** Echo round-trip delay in seconds, for the real app's "Delay" field. */
    static double echoDelaySeconds(double latDeg, double lonDeg, long utcMillis) {
        return 2.0 * topocentricDistanceKm(latDeg, lonDeg, utcMillis) / LIGHT_SPEED_KM_S;
    }
}
