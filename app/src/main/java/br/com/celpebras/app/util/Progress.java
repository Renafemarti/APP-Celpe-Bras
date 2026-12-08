package br.com.celpebras.app.util;

import java.util.List;

public final class Progress {
    public static final int RECENT_PRACTICES = 3;
    public static final double MAX_SCORE = 5.0;

    private Progress() {}
    public static int percent(List<Double> finalScoresNewestFirst) {
        double sum = 0;
        int count = 0;
        for (Double score : finalScoresNewestFirst) {
            if (score == null) continue;
            sum += score;
            if (++count == RECENT_PRACTICES) break;
        }
        if (count == 0) return 0;
        int percent = (int) Math.round(sum / count / MAX_SCORE * 100);
        return Math.max(0, Math.min(100, percent));
    }
}
