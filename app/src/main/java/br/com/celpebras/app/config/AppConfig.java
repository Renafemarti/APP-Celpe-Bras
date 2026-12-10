package br.com.celpebras.app.config;

import br.com.celpebras.app.BuildConfig;

public final class AppConfig {
    public static final int MIN_EVALUATION_SECONDS = 10;
    public static final int INPUT_SAMPLE_RATE = 16000;
    public static final int OUTPUT_SAMPLE_RATE = 24000;
    // false: o filtro de ruído do aparelho costuma cortar consoantes fracas (atrapalha sotaques)
    public static final boolean MIC_NOISE_SUPPRESSION = false;
    // VOICE_COMMUNICATION tem cancelamento de eco integrado (necessário no viva-voz). VOICE_RECOGNITION
    // capta mais alto, mas costuma causar eco: só use true com fone de ouvido.
    public static final boolean MIC_PREFER_RECOGNITION_SOURCE = false;
    // AGC do hardware varia muito entre aparelhos; o ganho digital abaixo é mais previsível
    public static final boolean MIC_HARDWARE_AGC = false;
    // no viva-voz, o mic fica mudo (envia silêncio) enquanto o modelo fala: evita que ele se ouça e pare
    public static final boolean MIC_MUTE_WHILE_MODEL_SPEAKS = true;
    public static final long MIC_ECHO_TAIL_MS = 400;
    // ganho digital adaptativo aplicado ao que é gravado e enviado ao modelo
    public static final boolean MIC_DIGITAL_GAIN = true;
    public static final float MIC_TARGET_RMS = 3000f;   // ~ -20 dBFS
    public static final float MIC_MAX_GAIN = 8f;        // até ~ +18 dB
    public static final float MIC_NOISE_GATE_RMS = 150f; // abaixo disso é silêncio: não aumenta o ganho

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