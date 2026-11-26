package br.com.celpebras.app;

import static org.junit.Assert.*;

import br.com.celpebras.app.session.TranscriptBuffer;
import org.junit.Test;

public class TranscriptBufferTest {
    @Test public void juntaFragmentosDoMesmoFalante() {
        TranscriptBuffer t = new TranscriptBuffer();
        t.addAgentFragment("Olá, ");
        t.addAgentFragment("como vai?");
        t.turnComplete();
        t.addUserFragment("Estou ");
        t.addUserFragment("bem");
        assertEquals("INTERLOCUTOR: Olá, como vai?\nALUNO: Estou bem\n", t.fullText());
        assertEquals("Estou bem", t.lastUserText());
        assertEquals("Olá, como vai?", t.lastAgentText());
    }

    @Test public void turnCompleteAbreNovaLinhaParaOMesmoFalante() {
        TranscriptBuffer t = new TranscriptBuffer();
        t.addAgentFragment("Primeira.");
        t.turnComplete();
        t.addAgentFragment("Segunda.");
        assertEquals("INTERLOCUTOR: Primeira.\nINTERLOCUTOR: Segunda.\n", t.fullText());
    }

    @Test public void vazioEEspacosExtras() {
        TranscriptBuffer t = new TranscriptBuffer();
        assertTrue(t.isEmpty());
        t.addUserFragment("  muito   espaço \n");
        assertEquals("ALUNO: muito espaço\n", t.fullText());
        assertEquals("", t.lastAgentText());
    }
}
