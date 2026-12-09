package br.com.celpebras.app.audio;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

final class AacEncoder {
    private static final long TIMEOUT_US = 10_000;
    private static final int MAX_IDLE_ROUNDS = 500;
    private final MediaCodec codec;
    private final MediaMuxer muxer;
    private final int sampleRate;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private int track = -1;
    private boolean muxerStarted;
    private long samplesFed;

    AacEncoder(File out, int sampleRate, int bitRate) throws IOException {
        this.sampleRate = sampleRate;
        MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitRate);
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024);
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaMuxer m = null;
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            m = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        } catch (IOException | RuntimeException e) {
            codec.release();
            if (m != null) m.release();
            throw e;
        }
        muxer = m;
    }

    void write(byte[] pcm, int length) throws IOException {
        int offset = 0;
        int idle = 0;
        while (offset < length) {
            int index = codec.dequeueInputBuffer(TIMEOUT_US);
            if (index >= 0) {
                idle = 0;
                ByteBuffer buffer = codec.getInputBuffer(index);
                buffer.clear();
                int n = Math.min(buffer.remaining(), length - offset) & ~1;
                buffer.put(pcm, offset, n);
                codec.queueInputBuffer(index, 0, n, samplesFed * 1_000_000L / sampleRate, 0);
                samplesFed += n / 2;
                offset += n;
            } else if (++idle > MAX_IDLE_ROUNDS) {
                throw new IOException("O codificador de áudio parou de responder.");
            }
            drain(false);
        }
    }

    void finish() throws IOException {
        int idle = 0;
        while (true) {
            int index = codec.dequeueInputBuffer(TIMEOUT_US);
            if (index >= 0) {
                codec.queueInputBuffer(index, 0, 0, samplesFed * 1_000_000L / sampleRate,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                break;
            }
            if (++idle > MAX_IDLE_ROUNDS) throw new IOException("O codificador de áudio parou de responder.");
            drain(false);
        }
        drain(true);
        try {
            codec.stop();
            if (muxerStarted) muxer.stop();
        } catch (RuntimeException e) {
            throw new IOException("Não foi possível finalizar o arquivo de áudio.", e);
        } finally {
            codec.release();
            muxer.release();
        }
    }

    void abort() {
        try {
            codec.stop();
        } catch (RuntimeException ignored) {
        }
        try {
            codec.release();
        } catch (RuntimeException ignored) {
        }
        try {
            muxer.release();
        } catch (RuntimeException ignored) {
        }
    }

    private void drain(boolean untilEnd) throws IOException {
        int idle = 0;
        while (true) {
            int index = codec.dequeueOutputBuffer(info, untilEnd ? TIMEOUT_US : 0);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!untilEnd) return;
                if (++idle > MAX_IDLE_ROUNDS) throw new IOException("O codificador de áudio parou de responder.");
            } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
                muxerStarted = true;
            } else if (index >= 0) {
                idle = 0;
                ByteBuffer data = codec.getOutputBuffer(index);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                if (info.size > 0 && muxerStarted) {
                    data.position(info.offset);
                    data.limit(info.offset + info.size);
                    muxer.writeSampleData(track, data, info);
                }
                codec.releaseOutputBuffer(index, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
            }
        }
    }
}
