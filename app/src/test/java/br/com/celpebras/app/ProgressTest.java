package br.com.celpebras.app;

import static org.junit.Assert.assertEquals;

import br.com.celpebras.app.util.Progress;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class ProgressTest {
    @Test
    public void noPracticesMeansZero() {
        assertEquals(0, Progress.percent(Collections.emptyList()));
    }

    @Test
    public void usesOnlyTheMostRecentPractices() {
        assertEquals(60, Progress.percent(Arrays.asList(4.0, 3.0, 2.0, 0.0)));
    }

    @Test
    public void ignoresPracticesWithoutScore() {
        assertEquals(70, Progress.percent(Arrays.asList(null, 3.5)));
    }

    @Test
    public void neverExceedsOneHundred() {
        assertEquals(100, Progress.percent(Collections.singletonList(7.0)));
    }
}
