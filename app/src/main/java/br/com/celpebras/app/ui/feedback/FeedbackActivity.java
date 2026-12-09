package br.com.celpebras.app.ui.feedback;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.HistorySync;
import br.com.celpebras.app.data.PracticeHistory;
import br.com.celpebras.app.data.model.EvaluationReport;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.login.AuthGuard;
import br.com.celpebras.app.ui.nav.BottomNav;
import br.com.celpebras.app.ui.result.ResultActivity;
import br.com.celpebras.app.util.Formatters;
import java.util.ArrayList;
import java.util.List;


public final class FeedbackActivity extends AppCompatActivity {
    /** Nota-alvo mostrada em cada medidor. */
    private static final double GOAL = 4.0;
    private static final int GAUGES_PER_ROW = 3;
    private static final int HIGHLIGHTS_PER_CARD = 3;
    private static final int HIGHLIGHT_MAX_CHARS = 110;

    private View contentGroup;
    private View emptyGroup;
    private LinearLayout gaugeContainer;
    private LinearLayout highlightsContainer;
    private TextView tvCriterionTitle;
    private TextView tvCriterionBody;

    private final List<View> gaugeCells = new ArrayList<>();
    private List<EvaluationReport.Item> items = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // fundo escuro: ícones claros na barra de status; barra de navegação clara: ícones escuros
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        if (AuthGuard.redirectIfSignedOut(this)) return;
        setContentView(R.layout.activity_feedback);
        SystemBars.applyPadding(findViewById(R.id.root), findViewById(R.id.bottomNav));

        contentGroup = findViewById(R.id.contentGroup);
        emptyGroup = findViewById(R.id.emptyGroup);
        gaugeContainer = findViewById(R.id.gaugeContainer);
        highlightsContainer = findViewById(R.id.highlightsContainer);
        tvCriterionTitle = findViewById(R.id.tvCriterionTitle);
        tvCriterionBody = findViewById(R.id.tvCriterionBody);

        BottomNav.setup(this, BottomNav.Tab.FEEDBACK);
        findViewById(R.id.btnHome).setOnClickListener(v -> BottomNav.go(this, BottomNav.Tab.HOME));
        findViewById(R.id.btnPractice).setOnClickListener(v -> BottomNav.go(this, BottomNav.Tab.ORAL));
        findViewById(R.id.btnEmptyAction).setOnClickListener(v -> BottomNav.go(this, BottomNav.Tab.ORAL));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (contentGroup == null) return;
        bind();
        HistorySync.refresh(this, this::bind);
    }

    private void bind() {
        List<PracticeHistory.Entry> history = PracticeHistory.get(this).all();
        boolean empty = history.isEmpty();
        emptyGroup.setVisibility(empty ? View.VISIBLE : View.GONE);
        contentGroup.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) return;

        PracticeHistory.Entry current = history.get(0);
        EvaluationReport previous = history.size() > 1 ? history.get(1).report : null;
        EvaluationReport report = current.report;

        ((TextView) findViewById(R.id.tvTask)).setText(getString(R.string.feedback_task, Formatters.date(current.timestamp)));
        ((TextView) findViewById(R.id.tvScore)).setText(Formatters.score(report.notaFinal, "–"));
        ((TextView) findViewById(R.id.tvLevel)).setText(report.nivel != null ? report.nivel : "");
        TextView summary = findViewById(R.id.tvSummary);
        String summaryText = Formatters.firstSentence(report.justificativaHolistica, 170);
        summary.setText(summaryText);
        summary.setVisibility(summaryText.isEmpty() ? View.GONE : View.VISIBLE);

        items = report.itens;
        buildGauges(previous);
        if (!items.isEmpty()) select(weakestIndex());
        else clearCriterion();

        buildHighlights(report);
        findViewById(R.id.btnFullReport).setOnClickListener(v ->
                startActivity(ResultActivity.historyIntent(this, report.toJson(), current.timestamp)));
    }

    private void buildGauges(EvaluationReport previous) {
        gaugeContainer.removeAllViews();
        gaugeCells.clear();
        LayoutInflater inflater = LayoutInflater.from(this);
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % GAUGES_PER_ROW == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBaselineAligned(false);
                gaugeContainer.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            EvaluationReport.Item item = items.get(i);
            View cell = inflater.inflate(R.layout.item_gauge, row, false);
            bindGauge(cell, item, previousItem(previous, item.nome));
            final int index = i;
            cell.setOnClickListener(v -> select(index));
            row.addView(cell);
            gaugeCells.add(cell);
        }
        // completa a última linha para os medidores manterem a mesma largura
        if (row != null) {
            for (int k = row.getChildCount(); k < GAUGES_PER_ROW; k++) {
                View filler = new View(this);
                row.addView(filler, new LinearLayout.LayoutParams(0, 0, 1f));
            }
        }
    }

    private void bindGauge(View cell, EvaluationReport.Item item, EvaluationReport.Item previousItem) {
        ((GaugeView) cell.findViewById(R.id.gauge)).setValues(item.nota, GOAL);
        ((TextView) cell.findViewById(R.id.tvName)).setText(item.nome);
        String goal = Formatters.scoreCompact(GOAL);
        ((TextView) cell.findViewById(R.id.tvGoal)).setText(getString(R.string.feedback_goal, goal));

        String delta;
        if (item.nota == null) {
            delta = getString(R.string.feedback_not_rated);
        } else if (previousItem == null || previousItem.nota == null) {
            delta = getString(R.string.feedback_delta_first);
        } else if (Formatters.sameScore(item.nota, previousItem.nota)) {
            delta = getString(R.string.feedback_delta_same);
        } else if (item.nota > previousItem.nota) {
            delta = getString(R.string.feedback_delta_up, Formatters.scoreDelta(item.nota, previousItem.nota));
        } else {
            delta = getString(R.string.feedback_delta_down, Formatters.scoreDelta(item.nota, previousItem.nota));
        }
        ((TextView) cell.findViewById(R.id.tvDelta)).setText(delta);

        String score = item.nota != null ? Formatters.scoreCompact(item.nota) : getString(R.string.feedback_not_rated);
        cell.setContentDescription(getString(R.string.feedback_gauge_description, item.nome, score, goal) + ", " + delta);
    }

    private static EvaluationReport.Item previousItem(EvaluationReport previous, String name) {
        if (previous == null || name == null) return null;
        for (EvaluationReport.Item candidate : previous.itens) {
            if (name.equalsIgnoreCase(candidate.nome)) return candidate;
        }
        return null;
    }

    /** O critério com a menor nota é o que abre selecionado: é onde há mais a melhorar. */
    private int weakestIndex() {
        int weakest = 0;
        Double lowest = null;
        for (int i = 0; i < items.size(); i++) {
            Double nota = items.get(i).nota;
            if (nota != null && (lowest == null || nota < lowest)) {
                lowest = nota;
                weakest = i;
            }
        }
        return weakest;
    }

    private void select(int index) {
        for (int i = 0; i < gaugeCells.size(); i++) gaugeCells.get(i).setSelected(i == index);
        EvaluationReport.Item item = items.get(index);
        boolean belowGoal = item.nota != null && item.nota < GOAL;

        String title = item.nome != null ? item.nome : "";
        if (item.nota != null) {
            title = getString(belowGoal ? R.string.feedback_below_goal : R.string.feedback_at_goal, title);
        }
        tvCriterionTitle.setText(title);
        tvCriterionBody.setText(item.justificativa != null ? item.justificativa : "");
    }

    private void clearCriterion() {
        tvCriterionTitle.setText("");
        tvCriterionBody.setText("");
    }

    private void buildHighlights(EvaluationReport report) {
        highlightsContainer.removeAllViews();
        EvaluationReport.Feedback feedback = report.feedback;
        addHighlightCard(R.string.hist_fb_strengths, R.color.green, feedback.pontosFortes);
        addHighlightCard(R.string.hist_fb_improve, R.color.feedback_amber, feedback.pontosAMelhorar);
        addHighlightCard(R.string.hist_fb_study, R.color.primary, feedback.sugestoesEstudo);
    }

    private void addHighlightCard(int titleRes, int colorRes, List<String> points) {
        if (points == null || points.isEmpty()) return;
        int color = ContextCompat.getColor(this, colorRes);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_soft);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));

        TextView title = new TextView(this);
        title.setText(titleRes);
        title.setTextSize(18);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setTextColor(color);
        card.addView(title);

        int shown = 0;
        for (String point : points) {
            String text = Formatters.firstSentence(point, HIGHLIGHT_MAX_CHARS);
            if (text.isEmpty()) continue;
            if (shown++ == HIGHLIGHTS_PER_CARD) break;
            TextView line = new TextView(this);
            line.setText("•  " + text);
            line.setTextSize(16);
            line.setLineSpacing(0f, 1.1f);
            line.setTextColor(ContextCompat.getColor(this, R.color.navy));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(8);
            card.addView(line, params);
        }
        if (shown == 0) return;

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (highlightsContainer.getChildCount() > 0) cardParams.topMargin = dp(12);
        highlightsContainer.addView(card, cardParams);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
