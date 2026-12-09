package br.com.celpebras.app.ui.progress;

import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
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
import br.com.celpebras.app.util.ScoreAverages;
import java.util.ArrayList;
import java.util.List;


public final class ProgressActivity extends AppCompatActivity {
    private View contentGroup;
    private View emptyGroup;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        if (AuthGuard.redirectIfSignedOut(this)) return;
        setContentView(R.layout.activity_progress);
        SystemBars.applyPadding(findViewById(R.id.root));

        contentGroup = findViewById(R.id.contentGroup);
        emptyGroup = findViewById(R.id.emptyGroup);

        findViewById(R.id.btnHome).setOnClickListener(v -> finish());
        findViewById(R.id.btnEmptyHome).setOnClickListener(v -> finish());
        findViewById(R.id.btnEmptyAction).setOnClickListener(v -> BottomNav.go(this, BottomNav.Tab.ORAL));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (contentGroup == null) return; // sem sessão: já foi redirecionado ao login
        bind();
        HistorySync.refresh(this, this::bind);
    }

    private void bind() {
        List<PracticeHistory.Entry> history = PracticeHistory.get(this).all();
        boolean empty = history.isEmpty();
        emptyGroup.setVisibility(empty ? View.VISIBLE : View.GONE);
        contentGroup.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) return;

        List<EvaluationReport> reports = new ArrayList<>();
        for (PracticeHistory.Entry entry : history) reports.add(entry.report);

        ((TextView) findViewById(R.id.tvSubtitle)).setText(
                getResources().getQuantityString(R.plurals.progress_subtitle, history.size(), history.size()));
        ((TextView) findViewById(R.id.tvAverage)).setText(
                Formatters.score(ScoreAverages.finalAverage(reports), "–"));

        fillCriteria(ScoreAverages.byCriterion(reports));
        fillHistory(history);
    }

    private void fillCriteria(List<ScoreAverages.Criterion> criteria) {
        View section = findViewById(R.id.sectionCriteria);
        LinearLayout container = findViewById(R.id.criteriaContainer);
        container.removeAllViews();
        section.setVisibility(criteria.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < criteria.size(); i++) {
            ScoreAverages.Criterion criterion = criteria.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView name = new TextView(this);
            name.setText(criterion.name);
            name.setTextSize(16);
            name.setTextColor(ContextCompat.getColor(this, R.color.navy));
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView value = new TextView(this);
            value.setText(getString(R.string.progress_criterion_value, Formatters.score(criterion.average, "–")));
            value.setTextSize(16);
            value.setTypeface(value.getTypeface(), android.graphics.Typeface.BOLD);
            value.setTextColor(ContextCompat.getColor(this, R.color.primary));
            row.addView(value, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) params.topMargin = Math.round(12 * getResources().getDisplayMetrics().density);
            container.addView(row, params);
        }
    }

    private void fillHistory(List<PracticeHistory.Entry> history) {
        LinearLayout container = findViewById(R.id.historyContainer);
        container.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (PracticeHistory.Entry entry : history) {
            View row = inflater.inflate(R.layout.item_history, container, false);
            EvaluationReport report = entry.report;
            String score = Formatters.score(report.notaFinal, "–");

            ((TextView) row.findViewById(R.id.tvDate)).setText(Formatters.dateTime(entry.timestamp));
            ((TextView) row.findViewById(R.id.tvScore)).setText(score);

            StringBuilder meta = new StringBuilder();
            if (report.nivel != null && !report.nivel.trim().isEmpty()) meta.append(report.nivel.trim());
            if (report.contexto != null && report.contexto.duracaoSegundos > 0) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(Formatters.clock(report.contexto.duracaoSegundos));
            }
            TextView tvMeta = (TextView) row.findViewById(R.id.tvMeta);
            tvMeta.setText(meta);
            tvMeta.setVisibility(meta.length() == 0 ? View.GONE : View.VISIBLE);

            row.setContentDescription(getString(R.string.hist_item_description,
                    Formatters.dateTime(entry.timestamp), score));
            row.setOnClickListener(v -> startActivity(
                    ResultActivity.historyIntent(this, report.toJson(), entry.timestamp)));
            container.addView(row);
        }
    }
}
