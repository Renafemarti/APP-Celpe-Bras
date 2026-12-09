package br.com.celpebras.app.audio;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import br.com.celpebras.app.config.AppConfig;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

public final class MicCapture {
    public interface Listener {
        void onChunk(byte[] pcm, int length);

        void onError(String message);
    }

    private static final int SAMPLE_RATE = 16000;
    private static final int CHUNK_BYTES = SAMPLE_RATE / 1000 * 40 * 2;

    private final Listener listener;
    private AudioRecord record;
    private AcousticEchoCanceler aec;
    private NoiseSuppressor ns;
    private AutomaticGainControl agc;
    private Thread thread;
    private volatile boolean running;
    private volatile float level;
    private volatile boolean muted;
    private volatile long bytesWritten;

    public MicCapture(Listener listener) {
        this.listener = listener;
    }

    public void start(File pcmFile) throws IOException {
        int minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBuffer <= 0) throw new IOException("Este aparelho não suporta captura de áudio em 16 kHz.");
        int bufferSize = Math.max(minBuffer * 2, CHUNK_BYTES * 8);

        record = create(MediaRecorder.AudioSource.VOICE_COMMUNICATION, bufferSize);
        if (record == null) record = create(MediaRecorder.AudioSource.MIC, bufferSize);
        if (record == null) throw new IOException("Não foi possível iniciar o microfone. Outro app pode estar usando.");

        int session = record.getAudioSessionId();
        if (AcousticEchoCanceler.isAvailable()) {
            aec = AcousticEchoCanceler.create(session);
            if (aec != null) aec.setEnabled(true);
        }
        if (NoiseSuppressor.isAvailable()) {
            ns = NoiseSuppressor.create(session);
            if (ns != null) ns.setEnabled(AppConfig.MIC_NOISE_SUPPRESSION);
        }
        if (AutomaticGainControl.isAvailable()) {
            agc = AutomaticGainControl.create(session);
            if (agc != null) agc.setEnabled(true);
        }

        final OutputStream out = new BufferedOutputStream(new FileOutputStream(pcmFile), 64 * 1024);
        running = true;
        record.startRecording();
        thread = new Thread(() -> loop(out), "celpe-mic");
        thread.start();
    }

    private AudioRecord create(int source, int bufferSize) {
        AudioRecord r = new AudioRecord(source, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, bufferSize);
        if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
        r.release();
        return null;
    }

    private void loop(OutputStream out) {
        byte[] buffer = new byte[CHUNK_BYTES];
        try {
            while (running) {
                int read = record.read(buffer, 0, buffer.length);
                if (read < 0) {
                    if (running) listener.onError("O microfone parou de responder (código " + read + ").");
                    break;
                }
                if (read == 0) continue;
                if (muted) { // mutado: não grava nem envia nada, mas continua lendo para não encher o buffer
                    level = 0f;
                    continue;
                }
                out.write(buffer, 0, read);
                bytesWritten += read;
                level = MicCaptureLevel.of(buffer, 0, read);
                // o consumidor usa o buffer de forma assíncrona: entrega uma cópia
                listener.onChunk(Arrays.copyOf(buffer, read), read);
            }
        } catch (IOException e) {
            if (running) listener.onError("Falha ao gravar o áudio no aparelho: " + e.getMessage());
        } finally {
            try {
                out.close();
            } catch (IOException ignored) {
            }
        }
    }

    public void stop() {
        running = false;
        Thread t = thread;
        if (record != null) {
            try {
                record.stop();
            } catch (IllegalStateException ignored) {
            }
        }
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (aec != null) aec.release();
        if (ns != null) ns.release();
        if (agc != null) agc.release();
        if (record != null) record.release();
        aec = null;
        ns = null;
        agc = null;
        record = null;
        thread = null;
        level = 0f;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
        if (muted) level = 0f;
    }

    public boolean isMuted() {
        return muted;
    }

    public float getLevel() {
        return level;
    }

    public long getBytesWritten() {
        return bytesWritten;
    }
}
