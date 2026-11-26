package br.com.celpebras.app.audio;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.util.concurrent.LinkedBlockingQueue;

public final class SpeakerPlayer {
    private static final int SAMPLE_RATE = 24000;
    private static final int SLICE_BYTES = SAMPLE_RATE / 1000 * 100 * 2;

    private static final class Chunk {
        final byte[] data;
        final int epoch;

        Chunk(byte[] data, int epoch) {
            this.data = data;
            this.epoch = epoch;
        }
    }

    private final LinkedBlockingQueue<Chunk> queue = new LinkedBlockingQueue<>();
    private AudioTrack track;
    private Thread thread;
    private volatile boolean running;
    private volatile int epoch;
    private volatile float level;
    private volatile long lastWriteMs;

    public void start() {
        int minBuffer = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufferSize = Math.max(minBuffer * 2, SAMPLE_RATE);
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
        track.play();
        running = true;
        thread = new Thread(this::loop, "celpe-speaker");
        thread.start();
    }

    public void play(byte[] pcm) {
        if (running && pcm != null && pcm.length > 0) queue.offer(new Chunk(pcm, epoch));
    }

    public void flush() {
        epoch++;
        queue.clear();
        AudioTrack t = track;
        if (t != null) {
            try {
                t.pause();
                t.flush();
                t.play();
            } catch (IllegalStateException ignored) {
            }
        }
        level = 0f;
    }

    private void loop() {
        while (running) {
            Chunk chunk;
            try {
                chunk = queue.take();
            } catch (InterruptedException e) {
                return;
            }
            for (int offset = 0; offset < chunk.data.length && running; offset += SLICE_BYTES) {
                if (chunk.epoch != epoch) break;
                int length = Math.min(SLICE_BYTES, chunk.data.length - offset);
                level = MicCaptureLevel.of(chunk.data, offset, length);
                lastWriteMs = System.currentTimeMillis();
                AudioTrack t = track;
                if (t == null || t.write(chunk.data, offset, length) < 0) break;
            }
            if (queue.isEmpty()) level = 0f;
        }
    }

    public boolean isSpeaking() {
        return !queue.isEmpty() || System.currentTimeMillis() - lastWriteMs < 300;
    }

    public float getLevel() {
        return isSpeaking() ? level : 0f;
    }

    public void stop() {
        running = false;
        queue.clear();
        if (thread != null) thread.interrupt();
        AudioTrack t = track;
        track = null;
        if (t != null) {
            try {
                t.stop();
            } catch (IllegalStateException ignored) {
            }
            t.release();
        }
        level = 0f;
    }
}
