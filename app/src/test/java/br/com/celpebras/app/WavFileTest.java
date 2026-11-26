package br.com.celpebras.app;

import static org.junit.Assert.*;

import br.com.celpebras.app.audio.WavFile;
import br.com.celpebras.app.util.Formatters;
import java.io.File;
import java.nio.file.Files;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;

public class WavFileTest {
    @Test public void cabecalhoWavValido() throws Exception {
        File pcm = File.createTempFile("celpe", ".pcm");
        File wav = File.createTempFile("celpe", ".wav");
        Files.write(pcm.toPath(), new byte[32000]);
        WavFile.fromPcm(pcm, wav, 16000);
        byte[] data = Files.readAllBytes(wav.toPath());
        assertEquals(44 + 32000, data.length);
        assertEquals("RIFF", new String(data, 0, 4));
        assertEquals("WAVE", new String(data, 8, 4));
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, b.getShort(20));
        assertEquals(1, b.getShort(22));
        assertEquals(16000, b.getInt(24));
        assertEquals(32000, b.getInt(28));
        assertEquals(16, b.getShort(34));
        assertEquals(32000, b.getInt(40));
        assertEquals(1.0, WavFile.seconds(32000, 16000), 0.001);
    }

    @Test public void formatadores() {
        assertEquals("02:05", Formatters.clock(125));
        assertEquals("00:00", Formatters.clock(-3));
        assertEquals("3,5", Formatters.score(3.5, "-"));
        assertEquals("-", Formatters.score(null, "-"));
    }
}
