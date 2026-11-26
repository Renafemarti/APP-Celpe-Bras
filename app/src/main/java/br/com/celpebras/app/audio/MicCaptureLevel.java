package br.com.celpebras.app.audio;

final class MicCaptureLevel {
    private MicCaptureLevel() {}

    static float of(byte[] pcm, int offset, int length) {
        int samples = length / 2;
        if (samples == 0) return 0f;
        double sum = 0;
        for (int i = offset; i + 1 < offset + length; i += 2) {
            short s = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            sum += (double) s * s;
        }
        return (float) Math.min(1.0, Math.sqrt(sum / samples) / 32768.0 * 4.0);
    }
}
