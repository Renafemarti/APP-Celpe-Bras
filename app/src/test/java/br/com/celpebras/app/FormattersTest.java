package br.com.celpebras.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.com.celpebras.app.util.Formatters;
import org.junit.Test;

public class FormattersTest {
    @Test
    public void scoreCompactDropsZeroDecimal() {
        assertEquals("3", Formatters.scoreCompact(3.0));
        assertEquals("3,5", Formatters.scoreCompact(3.5));
        assertEquals("0", Formatters.scoreCompact(0.0));
    }

    @Test
    public void scoreDeltaIsAbsoluteWithOneDecimal() {
        assertEquals("0,5", Formatters.scoreDelta(3.5, 3.0));
        assertEquals("0,5", Formatters.scoreDelta(3.0, 3.5));
    }

    @Test
    public void sameScoreIgnoresDifferencesBelowOneTenth() {
        assertTrue(Formatters.sameScore(3.0, 3.04));
        assertFalse(Formatters.sameScore(3.0, 3.5));
    }

    @Test
    public void firstSentenceStopsAtTheFirstPeriod() {
        assertEquals("O gênero está certo, mas o leitor não aparece.",
                Formatters.firstSentence("O gênero está certo, mas o leitor não aparece. Veja os detalhes abaixo.", 200));
    }

    @Test
    public void firstSentenceKeepsShortTextWithoutPunctuation() {
        assertEquals("Boa interação", Formatters.firstSentence("  Boa   interação ", 200));
    }

    @Test
    public void firstSentenceTruncatesLongSentences() {
        String text = "palavra ".repeat(40).trim();
        String result = Formatters.firstSentence(text, 50);
        assertTrue(result.endsWith("…"));
        assertTrue(result.length() <= 51);
    }

    @Test
    public void firstSentenceHandlesNull() {
        assertEquals("", Formatters.firstSentence(null, 50));
    }
}
