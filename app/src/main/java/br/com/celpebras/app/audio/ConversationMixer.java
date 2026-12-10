package br.com.celpebras.app.audio;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

public final class ConversationMixer {
    private static final int BLOCK_BYTES = 32 * 1024;
    private static final int BIT_RATE = 32_000;


    private static final int TARGET_PEAK = 16_000;
    private static final float MAX_GAIN = 8f;

    private ConversationMixer() {}


    public static void mixToAac(File userWav, File modelPcm, File outM4a) throws IOException {
        float userGain = userGain(userWav);
        AacEncoder encoder = new AacEncoder(outM4a, ModelTrack.OUTPUT_RATE, BIT_RATE);
        boolean done = false;
        try (InputStream user = new BufferedInputStream(new FileInputStream(userWav), BLOCK_BYTES);
             InputStream model = new BufferedInputStream(new FileInputStream(modelPcm), BLOCK_BYTES)) {
            skipFully(user, WavFile.HEADER_BYTES);
            byte[] userBlock = new byte[BLOCK_BYTES];
            byte[] modelBlock = new byte[BLOCK_BYTES];
            byte[] mixed = new byte[BLOCK_BYTES];
            while (true) {
                int userRead = readFully(user, userBlock);
                int modelRead = readFully(model, modelBlock);
                if (userRead <= 0 && modelRead <= 0) break;
                int length = mixBlock(userBlock, Math.max(userRead, 0), modelBlock, Math.max(modelRead, 0), mixed, userGain);
                encoder.write(mixed, length);
            }
            encoder.finish();
            done = true;
        } finally {
            if (!done) encoder.abort();
        }
    }

    static float userGain(File userWav) {
        int[] histogram = new int[256]; // |amostra| / 128
        long total = 0;
        try (InputStream in = new BufferedInputStream(new FileInputStream(userWav), BLOCK_BYTES)) {
            skipFully(in, WavFile.HEADER_BYTES);
            byte[] block = new byte[BLOCK_BYTES];
            int read;
            while ((read = readFully(in, block)) > 0) {
                for (int i = 0; i + 1 < read; i += 2) {
                    int v = Math.abs(sample(block, i));
                    histogram[Math.min(255, v >> 7)]++;
                    total++;
                }
                if (read < block.length) break;
            }
        } catch (IOException e) {
            return 1f;
        }
        if (total == 0) return 1f;
        long limit = (long) (total * 0.995);
        long seen = 0;
        int peak = 1;
        for (int bin = 0; bin < histogram.length; bin++) {
            seen += histogram[bin];
            if (seen >= limit) {
                peak = (bin + 1) << 7;
                break;
            }
        }
        float gain = (float) TARGET_PEAK / Math.max(peak, 1);
        return Math.max(1f, Math.min(MAX_GAIN, gain));
    }

    static int mixBlock(byte[] a, int aLength, byte[] b, int bLength, byte[] out) {
        return mixBlock(a, aLength, b, bLength, out, 1f);
    }
    static int mixBlock(byte[] a, int aLength, byte[] b, int bLength, byte[] out, float gainA) {
        int length = Math.max(aLength, bLength) & ~1;
        for (int i = 0; i < length; i += 2) {
            int sum = (i < aLength ? Math.round(sample(a, i) * gainA) : 0) + (i < bLength ? sample(b, i) : 0);
            if (sum > Short.MAX_VALUE) sum = Short.MAX_VALUE;
            if (sum < Short.MIN_VALUE) sum = Short.MIN_VALUE;
            out[i] = (byte) sum;
            out[i + 1] = (byte) (sum >> 8);
        }
        return length;
    }

    private static int sample(byte[] pcm, int offset) {
        return (short) ((pcm[offset] & 0xFF) | (pcm[offset + 1] << 8));
    }

    private static int readFully(InputStream in, byte[] buffer) throws IOException {
        int total = 0;
        while (total < buffer.length) {
            int read = in.read(buffer, total, buffer.length - total);
            if (read < 0) break;
            total += read;
        }
        return total;
    }

    private static void skipFully(InputStream in, long bytes) throws IOException {
        long left = bytes;
        while (left > 0) {
            long skipped = in.skip(left);
            if (skipped <= 0) {
                if (in.read() < 0) return;
                skipped = 1;
            }
            left -= skipped;
        }
    }
}