package br.com.celpebras.app.config;

import br.com.celpebras.app.BuildConfig;

public final class AppConfig {
    public static final int MIN_EVALUATION_SECONDS = 10;
    public static final int INPUT_SAMPLE_RATE = 16000;
    public static final int OUTPUT_SAMPLE_RATE = 24000;
    // false: o filtro de ruído do aparelho costuma cortar consoantes fracas (atrapalha sotaques)
    public static final boolean MIC_NOISE_SUPPRESSION = false;

    private AppConfig() {}

    public static String apiBaseUrl() {
        String url = BuildConfig.API_BASE_URL.trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public static String appKey() {
        return BuildConfig.APP_KEY;
    }

    public static String supabaseUrl() {
        String url = BuildConfig.SUPABASE_URL.trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public static String supabaseAnonKey() {
        return BuildConfig.SUPABASE_ANON_KEY.trim();
    }
}
