package br.com.celpebras.app.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.function.LongSupplier;

public final class ModelTrack {
    public static final int OUTPUT_RATE = 16000;
    private static final int INPUT_RATE = 24000;

    private final RandomAccessFile file;
    private final LongSupplier clockMs;
    private final long startedAtMs;
    private long samples;
    private boolean closed;

    public ModelTrack(File pcmFile, LongSupplier clockMs, long startedAtMs) throws IOException {
        this.file = new RandomAccessFile(pcmFile, "rw");
        this.file.setLength(0);
        this.clockMs = clockMs;
        this.startedAtMs = startedAtMs;
    }

    public synchronized void add(byte[] pcm24k) {
        if (closed || pcm24k == null || pcm24k.length < 4) return;
        try {
            long now = nowSamples();
            if (now > samples) {
                file.write(new byte[(int) ((now - samples) * 2)]);
                samples = now;
            }
            byte[] out = resample24kTo16k(pcm24k);
            file.write(out);
            samples += out.length / 2;
        } catch (IOException | RuntimeException e) {
            closeQuietly();
        }
    }

    public synchronized void interrupt() {
        if (closed) return;
        try {
            long now = nowSamples();
            if (samples > now) {
                file.setLength(now * 2);
                file.seek(now * 2);
                samples = now;
            }
        } catch (IOException e) {
            closeQuietly();
        }
    }

    public synchronized void close() {
        closeQuietly();
    }

    private void closeQuietly() {
        closed = true;
        try {
            file.close();
        } catch (IOException ignored) {
        }
    }

    private long nowSamples() {
        return Math.max(0, clockMs.getAsLong() - startedAtMs) * OUTPUT_RATE / 1000;
    }

    static byte[] resample24kTo16k(byte[] in) {
        int count = in.length / 2;
        if (count == 0) return new byte[0];
        int outCount = (int) ((long) count * OUTPUT_RATE / INPUT_RATE);
        byte[] out = new byte[outCount * 2];
        for (int i = 0; i < outCount; i++) {
            double position = i * (double) INPUT_RATE / OUTPUT_RATE;
            int index = (int) position;
            double fraction = position - index;
            int a = sample(in, index);
            int b = sample(in, Math.min(index + 1, count - 1));
            int value = (int) Math.round(a + (b - a) * fraction);
            out[i * 2] = (byte) value;
            out[i * 2 + 1] = (byte) (value >> 8);
        }
        return out;
    }

    private static int sample(byte[] pcm, int index) {
        return (short) ((pcm[index * 2] & 0xFF) | (pcm[index * 2 + 1] << 8));
    }
}
