package com.liquidlens.app;

import java.util.Locale;

final class Util {
    private Util() {}

    static String fmtTime(double seconds) {
        int s = (int) Math.max(0, seconds);
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60);
    }

    /** HH:MM:SS (matches the colon-to-dash file naming of the Python script). */
    static String secondsToTimestamp(double seconds) { return fmtTime(seconds); }

    static String clip(String s, int n) { return s == null ? "" : (s.length() <= n ? s : s.substring(0, n)); }
}
