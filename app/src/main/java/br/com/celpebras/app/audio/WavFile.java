package br.com.celpebras.app.audio;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class WavFile {
    public static final int HEADER_BYTES = 44;

    private WavFile() {}

    public static byte[] header(long pcmBytes, int sampleRate, int channels) {
        int bitsPerSample = 16;
        int byteRate = sampleRate * channels * bitsPerSample / 8;
        ByteBuffer b = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R', 'I', 'F', 'F'});
        b.putInt((int) (36 + pcmBytes));
        b.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
        b.putInt(16);
        b.putShort((short) 1);
        b.putShort((short) channels);
        b.putInt(sampleRate);
        b.putInt(byteRate);
        b.putShort((short) (channels * bitsPerSample / 8));
        b.putShort((short) bitsPerSample);
        b.put(new byte[]{'d', 'a', 't', 'a'});
        b.putInt((int) pcmBytes);
        return b.array();
    }

    public static void fromPcm(File pcm, File wav, int sampleRate) throws IOException {
        long length = pcm.length();
        try (InputStream in = new BufferedInputStream(new FileInputStream(pcm));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(wav))) {
            out.write(header(length, sampleRate, 1));
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        }
    }

    public static double seconds(long pcmBytes, int sampleRate) {
        return pcmBytes / (double) (sampleRate * 2);
    }
}
