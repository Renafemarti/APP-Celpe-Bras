package br.com.celpebras.app.util;

import br.com.celpebras.app.data.model.EvaluationReport;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;


public final class ScoreAverages {
    public static final class Criterion {
        public final String name;
        public final double average;

        Criterion(String name, double average) {
            this.name = name;
            this.average = average;
        }
    }

    private ScoreAverages() {}


    public static Double finalAverage(List<EvaluationReport> reports) {
        double sum = 0;
        int count = 0;
        for (EvaluationReport report : reports) {
            if (report.notaFinal == null) continue;
            sum += report.notaFinal;
            count++;
        }
        return count == 0 ? null : sum / count;
    }


    public static List<Criterion> byCriterion(List<EvaluationReport> reports) {
        Map<String, double[]> totals = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (EvaluationReport report : reports) {
            for (EvaluationReport.Item item : report.itens) {
                if (item.nome == null || item.nota == null) continue;
                String key = item.nome.trim().toLowerCase(Locale.ROOT);
                names.putIfAbsent(key, item.nome.trim());
                double[] total = totals.computeIfAbsent(key, k -> new double[2]);
                total[0] += item.nota;
                total[1] += 1;
            }
        }
        List<Criterion> result = new ArrayList<>();
        for (Map.Entry<String, double[]> entry : totals.entrySet()) {
            result.add(new Criterion(names.get(entry.getKey()), entry.getValue()[0] / entry.getValue()[1]));
        }
        Collections.sort(result, (a, b) -> Double.compare(a.average, b.average));
        return result;
    }
}
