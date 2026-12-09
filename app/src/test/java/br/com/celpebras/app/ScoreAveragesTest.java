package br.com.celpebras.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import br.com.celpebras.app.data.model.EvaluationReport;
import br.com.celpebras.app.util.ScoreAverages;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ScoreAveragesTest {
    private static EvaluationReport report(Double finalScore, Object... nameAndScore) {
        EvaluationReport report = new EvaluationReport();
        report.notaFinal = finalScore;
        for (int i = 0; i < nameAndScore.length; i += 2) {
            EvaluationReport.Item item = new EvaluationReport.Item();
            item.nome = (String) nameAndScore[i];
            item.nota = (Double) nameAndScore[i + 1];
            report.itens.add(item);
        }
        return report;
    }

    @Test
    public void mediaDasNotasFinaisIgnoraPraticasSemNota() {
        List<EvaluationReport> reports = Arrays.asList(report(2.0), report(null), report(3.0));
        assertEquals(2.5, ScoreAverages.finalAverage(reports), 1e-9);
        assertNull(ScoreAverages.finalAverage(new ArrayList<>()));
    }

    @Test
    public void mediaPorCriterioVemDoMaisFracoParaOMaisForte() {
        List<EvaluationReport> reports = Arrays.asList(
                report(2.0, "Fluência", 2.0, "Pronúncia", 4.0),
                report(3.0, "fluência ", 3.0, "Pronúncia", 3.0, "Léxico", null));
        List<ScoreAverages.Criterion> result = ScoreAverages.byCriterion(reports);
        assertEquals(2, result.size());
        assertEquals("Fluência", result.get(0).name);
        assertEquals(2.5, result.get(0).average, 1e-9);
        assertEquals("Pronúncia", result.get(1).name);
        assertEquals(3.5, result.get(1).average, 1e-9);
    }
}
