package br.com.celpebras.app.util;

import java.util.Locale;

public final class Formatters {
    private static final Locale PT_BR = new Locale("pt", "BR");

    private Formatters() {}

    public static String clock(long totalSeconds) {
        long s = Math.max(0, totalSeconds);
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    public static String score(Double value, String fallback) {
        if (value == null) return fallback;
        return String.format(PT_BR, "%.1f", value);
    }
}
