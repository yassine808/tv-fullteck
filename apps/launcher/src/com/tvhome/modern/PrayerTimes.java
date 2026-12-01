package com.tvhome.modern;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Prayer times for Rabat-Salé, Moroccan Ministry of Habous convention:
 * Fajr 19°, Isha 17°, Asr shadow factor 1, a few minutes of precaution after
 * Dhuhr and Maghrib. Same maths as preview/screensaver.template.html.
 * Tune ADJ_MIN if your mosque's timetable differs by a minute or two.
 */
final class PrayerTimes {
    private PrayerTimes() {}

    static final double LAT = 34.02, LNG = -6.83;
    static final double FAJR_ANGLE = 19, ISHA_ANGLE = 17;
    static final String[] KEYS = {"fajr", "dhuhr", "asr", "maghrib", "isha"};
    static final String[] AR = {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};
    static final String[] FR = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};
    /** minutes added to each prayer: fajr, dhuhr, asr, maghrib, isha */
    static final int[] ADJ_MIN = {0, 5, 0, 5, 0};

    /** Five prayer times (epoch millis) for the local calendar day containing {@code dayMillis}. */
    static long[] forDay(long dayMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dayMillis);
        int y = c.get(Calendar.YEAR), m = c.get(Calendar.MONTH) + 1, d = c.get(Calendar.DAY_OF_MONTH);
        c.set(y, m - 1, d, 12, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        double tz = TimeZone.getDefault().getOffset(c.getTimeInMillis()) / 3_600_000.0;

        int yy = m <= 2 ? y - 1 : y, mm = m <= 2 ? m + 12 : m;
        int A = yy / 100, B = 2 - A + A / 4;
        double jd = Math.floor(365.25 * (yy + 4716)) + Math.floor(30.6001 * (mm + 1)) + d + B - 1524.5 - LNG / 360;

        double[] raw = {
            angleTime(jd, FAJR_ANGLE, 5 / 24.0, true),
            noon(jd, 12 / 24.0),
            asr(jd, 13 / 24.0),
            angleTime(jd, 0.833, 18 / 24.0, false),
            angleTime(jd, ISHA_ANGLE, 18 / 24.0, false),
        };
        long[] out = new long[5];
        for (int i = 0; i < 5; i++) {
            double h = raw[i] + tz - LNG / 15 + ADJ_MIN[i] / 60.0;
            int min = (int) Math.round(h * 60);
            // Resolve the wall clock through the zone. Adding hours to the epoch of
            // local midnight is one hour off on DST switch days: the offset at the
            // prayer then differs from the offset at midnight.
            c.set(y, m - 1, d, 0, 0, 0);
            c.set(Calendar.MILLISECOND, 0);
            c.add(Calendar.DAY_OF_MONTH, Math.floorDiv(min, 1440));
            c.set(Calendar.HOUR_OF_DAY, Math.floorMod(min, 1440) / 60);
            c.set(Calendar.MINUTE, Math.floorMod(min, 60));
            out[i] = c.getTimeInMillis();
        }
        return out;
    }

    private static double[] sun(double jd) {
        double D = jd - 2451545.0;
        double g = fix(357.529 + 0.98560028 * D, 360), q = fix(280.459 + 0.98564736 * D, 360);
        double L = fix(q + 1.915 * sin(g) + 0.020 * sin(2 * g), 360), e = 23.439 - 0.00000036 * D;
        double RA = fix(Math.toDegrees(Math.atan2(cos(e) * sin(L), cos(L))) / 15, 24);
        return new double[]{Math.toDegrees(Math.asin(sin(e) * sin(L))), q / 15 - RA}; // decl, eqt
    }

    private static double noon(double jd, double t) { return fix(12 - sun(jd + t)[1], 24); }

    private static double angleTime(double jd, double angle, double t, boolean ccw) {
        double dec = sun(jd + t)[0];
        double T = Math.toDegrees(Math.acos((-sin(angle) - sin(dec) * sin(LAT)) / (cos(dec) * cos(LAT)))) / 15;
        return noon(jd, t) + (ccw ? -T : T);
    }

    private static double asr(double jd, double t) {
        double dec = sun(jd + t)[0];
        double angle = -Math.toDegrees(Math.atan(1 / (1 + Math.tan(Math.toRadians(Math.abs(LAT - dec))))));
        return angleTime(jd, angle, t, false);
    }

    private static double sin(double d) { return Math.sin(Math.toRadians(d)); }
    private static double cos(double d) { return Math.cos(Math.toRadians(d)); }
    private static double fix(double a, double b) { a = a - b * Math.floor(a / b); return a < 0 ? a + b : a; }

    /**
     * Sun over Rabat at an instant: {altitude, hour angle} in degrees. Altitude drives the
     * screensaver's sky colours; the hour angle (negative = morning) places the sun's glow.
     */
    static double[] sunPos(long millis) {
        double jd = millis / 86_400_000.0 + 2440587.5;
        double[] s = sun(jd);   // decl, equation of time (hours)
        double utcH = ((millis % 86_400_000L) + 86_400_000L) % 86_400_000L / 3_600_000.0;
        double solar = utcH + LNG / 15 + s[1];
        double H = 15 * (solar - 12);
        double alt = Math.toDegrees(Math.asin(sin(LAT) * sin(s[0]) + cos(LAT) * cos(s[0]) * cos(H)));
        return new double[]{alt, fix(H + 180, 360) - 180};
    }

    /** Index of the next prayer strictly after {@code now} today, or -1 if Isha has passed. */
    static int nextIndex(long[] t, long now) {
        for (int i = 0; i < 5; i++) if (t[i] > now) return i;
        return -1;
    }
}
