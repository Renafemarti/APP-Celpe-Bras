package br.com.celpebras.app.ui.progress;

import android.os.Bundle;
import android.view.Gravity;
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
import br.com.celpebras.app.util.Formatters;
import br.com.celpebras.app.util.ProgressStats;
import java.util.ArrayList;
import java.util.List;

/**
 * "Meu progresso": média das notas, média por critério, onde focar e os pontos a melhorar,
 * pontos fortes e sugestões de estudo reunidos das práticas avaliadas. Sem gráficos.
 */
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
        View.OnClickListener practice = v -> BottomNav.go(this, BottomNav.Tab.ORAL);
        findViewById(R.id.btnPractice).setOnClickListener(practice);
        findViewById(R.id.btnEmptyAction).setOnClickListener(practice);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (contentGroup == null) return; // sem sessão: já foi redirecionado ao login
        bind();
        HistorySync.refresh(this, this::bind);
    }

    private void bind() {
        List<EvaluationReport> reports = new ArrayList<>();
        for (PracticeHistory.Entry entry : PracticeHistory.get(this).all()) reports.add(entry.report);
        boolean empty = reports.isEmpty();
        emptyGroup.setVisibility(empty ? View.VISIBLE : View.GONE);
        contentGroup.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) return;

        ProgressStats stats = ProgressStats.from(reports);

        ((TextView) findViewById(R.id.tvSubtitle)).setText(
                getResources().getQuantityString(R.plurals.progress_subtitle, stats.count, stats.count));
        ((TextView) findViewById(R.id.tvAverage)).setText(Formatters.score(stats.average, "–"));
        ((TextView) findViewById(R.id.tvAverageNote)).setText(R.string.progress_average_note);
        ((TextView) findViewById(R.id.tvBest)).setText(Formatters.score(stats.best, "–"));
        ((TextView) findViewById(R.id.tvLast)).setText(Formatters.score(stats.last, "–"));
        ((TextView) findViewById(R.id.tvCount)).setText(String.valueOf(stats.count));

        ProgressStats.CriterionAverage weakest = stats.weakest();
        View focus = findViewById(R.id.sectionFocus);
        if (weakest == null) {
            focus.setVisibility(View.GONE);
        } else {
            focus.setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.tvFocus)).setText(
                    getString(R.string.progress_focus_text, weakest.name, Formatters.score(weakest.average, "–")));
        }

        fillCriteria(stats);
        fillBullets(R.id.sectionImprove, R.id.improveContainer, stats.improve);
        fillBullets(R.id.sectionStrengths, R.id.strengthsContainer, stats.strengths);
        fillBullets(R.id.sectionStudy, R.id.studyContainer, stats.study);
    }

    private void fillCriteria(ProgressStats stats) {
        View section = findViewById(R.id.sectionCriteria);
        LinearLayout container = findViewById(R.id.criteriaContainer);
        container.removeAllViews();
        section.setVisibility(stats.criteria.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < stats.criteria.size(); i++) {
            ProgressStats.CriterionAverage criterion = stats.criteria.get(i);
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
            if (i > 0) params.topMargin = dp(12);
            container.addView(row, params);
        }
    }

    private void fillBullets(int sectionId, int containerId, List<String> points) {
        View section = findViewById(sectionId);
        LinearLayout container = findViewById(containerId);
        container.removeAllViews();
        section.setVisibility(points.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < points.size(); i++) {
            TextView bullet = new TextView(this);
            bullet.setText("•  " + points.get(i));
            bullet.setTextSize(16);
            bullet.setLineSpacing(0f, 1.1f);
            bullet.setTextColor(ContextCompat.getColor(this, R.color.body_indigo));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) params.topMargin = dp(10);
            container.addView(bullet, params);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
