package br.com.celpebras.app.util;

import java.text.SimpleDateFormat;
import java.util.Date;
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

    public static String scoreCompact(double value) {
        String text = String.format(PT_BR, "%.1f", value);
        return text.endsWith(",0") ? text.substring(0, text.length() - 2) : text;
    }

    public static String scoreDelta(double current, double previous) {
        return String.format(PT_BR, "%.1f", Math.abs(current - previous));
    }

    public static boolean sameScore(double current, double previous) {
        return Math.round(current * 10) == Math.round(previous * 10);
    }

    public static String date(long millis) {
        return new SimpleDateFormat("dd/MM/yyyy", PT_BR).format(new Date(millis));
    }

    public static String dateTime(long millis) {
        return new SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", PT_BR).format(new Date(millis));
    }

    public static String firstSentence(String text, int maxChars) {
        if (text == null) return "";
        String t = text.trim().replaceAll("\\s+", " ");
        int end = -1;
        for (int i = 12; i < t.length() - 1; i++) {
            char c = t.charAt(i);
            if ((c == '.' || c == '!' || c == '?') && Character.isWhitespace(t.charAt(i + 1))) {
                end = i + 1;
                break;
            }
        }
        String sentence = end > 0 ? t.substring(0, end) : t;
        if (sentence.length() > maxChars) {
            int cut = sentence.lastIndexOf(' ', maxChars);
            if (cut < maxChars / 2) cut = maxChars;
            sentence = sentence.substring(0, cut).trim() + "…";
        }
        return sentence;
    }
}
