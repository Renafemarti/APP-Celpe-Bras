package br.com.celpebras.app.util;

import br.com.celpebras.app.data.model.EvaluationReport;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Números da tela "Meu progresso", calculados a partir do histórico de relatórios. */
public final class ProgressStats {
    /** Quantos pontos de cada lista (a melhorar, fortes, estudo) aparecem na tela. */
    public static final int MAX_POINTS = 6;

    public static final class CriterionAverage {
        public final String name;
        public final double average;

        CriterionAverage(String name, double average) {
            this.name = name;
            this.average = average;
        }
    }

    /** Quantidade de práticas avaliadas. */
    public final int count;
    /** Média das notas finais de todas as práticas com nota; {@code null} se nenhuma tem nota. */
    public final Double average;
    public final Double best;
    public final Double last;
    /** Média das últimas práticas em % da nota máxima (a mesma da tela inicial). */
    public final int recentPercent;
    /** Média por critério, do mais fraco para o mais forte. */
    public final List<CriterionAverage> criteria;
    public final List<String> improve;
    public final List<String> strengths;
    public final List<String> study;

    private ProgressStats(int count, Double average, Double best, Double last, int recentPercent,
                          List<CriterionAverage> criteria, List<String> improve, List<String> strengths,
                          List<String> study) {
        this.count = count;
        this.average = average;
        this.best = best;
        this.last = last;
        this.recentPercent = recentPercent;
        this.criteria = criteria;
        this.improve = improve;
        this.strengths = strengths;
        this.study = study;
    }

    /** O critério com a menor média (onde focar), ou {@code null} sem critérios avaliados. */
    public CriterionAverage weakest() {
        return criteria.isEmpty() ? null : criteria.get(0);
    }

    /** @param newestFirst relatórios da prática mais recente para a mais antiga */
    public static ProgressStats from(List<EvaluationReport> newestFirst) {
        double sum = 0;
        int scored = 0;
        Double best = null;
        Double last = null;
        List<Double> finals = new ArrayList<>();
        Map<String, double[]> perCriterion = new LinkedHashMap<>(); // chave -> {soma, quantidade}
        Map<String, String> displayNames = new LinkedHashMap<>();

        for (EvaluationReport report : newestFirst) {
            finals.add(report.notaFinal);
            if (report.notaFinal != null) {
                sum += report.notaFinal;
                scored++;
                if (last == null) last = report.notaFinal;
                if (best == null || report.notaFinal > best) best = report.notaFinal;
            }
            for (EvaluationReport.Item item : report.itens) {
                if (item.nome == null || item.nota == null) continue;
                String key = normalize(item.nome);
                if (key.isEmpty()) continue;
                displayNames.putIfAbsent(key, item.nome.trim());
                double[] acc = perCriterion.computeIfAbsent(key, k -> new double[2]);
                acc[0] += item.nota;
                acc[1] += 1;
            }
        }

        List<CriterionAverage> criteria = new ArrayList<>();
        for (Map.Entry<String, double[]> entry : perCriterion.entrySet()) {
            double[] acc = entry.getValue();
            criteria.add(new CriterionAverage(displayNames.get(entry.getKey()), acc[0] / acc[1]));
        }
        Collections.sort(criteria, (a, b) -> Double.compare(a.average, b.average)); // estável: empate mantém a ordem

        Set<String> improve = new LinkedHashSet<>();
        Set<String> strengths = new LinkedHashSet<>();
        Set<String> study = new LinkedHashSet<>();
        Set<String> seen = new LinkedHashSet<>();
        for (EvaluationReport report : newestFirst) {
            collect(report.feedback.pontosAMelhorar, "i", improve, seen);
            collect(report.feedback.pontosFortes, "f", strengths, seen);
            collect(report.feedback.sugestoesEstudo, "s", study, seen);
        }

        return new ProgressStats(
                newestFirst.size(),
                scored == 0 ? null : sum / scored,
                best,
                last,
                Progress.percent(finals),
                criteria,
                new ArrayList<>(improve),
                new ArrayList<>(strengths),
                new ArrayList<>(study));
    }

    private static void collect(List<String> source, String kind, Set<String> target, Set<String> seen) {
        if (source == null) return;
        for (String text : source) {
            if (target.size() >= MAX_POINTS) return;
            if (text == null) continue;
            String clean = text.trim().replaceAll("\\s+", " ");
            if (clean.isEmpty()) continue;
            // a mesma frase em práticas diferentes aparece uma vez só (a da prática mais recente)
            if (seen.add(kind + "|" + normalize(clean))) target.add(clean);
        }
    }

    private static String normalize(String text) {
        return text.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
