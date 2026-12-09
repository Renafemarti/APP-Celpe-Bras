package br.com.celpebras.app.ui.result;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.model.EvaluationReport;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.nav.BottomNav;
import br.com.celpebras.app.util.Formatters;
import java.util.List;

public final class ResultActivity extends AppCompatActivity {
    private static final String EXTRA_REPORT = "report_json";

    private static final String EXTRA_GUEST = "guest";
    private static final String EXTRA_TIMESTAMP = "history_timestamp";

    private ConversationPlayerController conversationPlayer;

    public static Intent intent(Context context, String reportJson) {
        return intent(context, reportJson, false);
    }

    /** {@code guest}: visitante, a avaliação é só exibida (não foi guardada em nenhuma conta). */
    public static Intent intent(Context context, String reportJson, boolean guest) {
        return new Intent(context, ResultActivity.class)
                .putExtra(EXTRA_REPORT, reportJson)
                .putExtra(EXTRA_GUEST, guest);
    }

    /** Abre o detalhamento de uma prática já feita (histórico ou Feedbacks), com a data dela. */
    public static Intent historyIntent(Context context, String reportJson, long timestamp) {
        return intent(context, reportJson, false).putExtra(EXTRA_TIMESTAMP, timestamp);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);

        EvaluationReport report;
        try {
            report = EvaluationReport.fromJson(getIntent().getStringExtra(EXTRA_REPORT));
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.result_load_error, Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        setContentView(R.layout.activity_result);
        SystemBars.applyPadding(findViewById(R.id.root));
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnAgain).setOnClickListener(v -> finish());
        boolean history = getIntent().hasExtra(EXTRA_TIMESTAMP);
        if (history) {
            // prática antiga: mostra a data no lugar de "Prática concluída!", sem "Praticar novamente"
            ((TextView) findViewById(R.id.tvDone)).setText(getString(R.string.hist_done_date,
                    Formatters.dateTime(getIntent().getLongExtra(EXTRA_TIMESTAMP, 0L))));
            findViewById(R.id.btnAgain).setVisibility(View.GONE);
            BottomNav.setup(this, BottomNav.Tab.FEEDBACK, tab -> BottomNav.go(this, tab));
        } else if (getIntent().getBooleanExtra(EXTRA_GUEST, false)) {
            findViewById(R.id.bottomNav).setVisibility(View.GONE);
            findViewById(R.id.tvGuestNotice).setVisibility(View.VISIBLE);
        } else {
            BottomNav.setup(this, BottomNav.Tab.ORAL, tab -> {
                if (tab == BottomNav.Tab.ORAL) finish();
                else BottomNav.go(this, tab);
            });
        }

        if (!getIntent().getBooleanExtra(EXTRA_GUEST, false)) {
            conversationPlayer = ConversationPlayerController.attach(
                    this, findViewById(R.id.conversationCard), report.audioId);
        }

        bindScore(report);
        bindCriteria(report);
        bindFeedback(report);
        bindFooter(report);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (conversationPlayer != null) conversationPlayer.pause();
    }

    @Override
    protected void onDestroy() {
        if (conversationPlayer != null) conversationPlayer.release();
        super.onDestroy();
    }

    private void bindScore(EvaluationReport report) {
        ((TextView) findViewById(R.id.tvFinalScore)).setText(Formatters.score(report.notaFinal, "–"));
        ((TextView) findViewById(R.id.tvLevel)).setText(report.nivel != null ? report.nivel : "");
        StringBuilder meta = new StringBuilder();
        if (report.contexto != null) {
            if (report.contexto.tema != null) meta.append(report.contexto.tema);
            if (report.contexto.duracaoSegundos > 0) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(Formatters.clock(report.contexto.duracaoSegundos));
            }
        }
        ((TextView) findViewById(R.id.tvTheme)).setText(meta);
    }

    private void bindCriteria(EvaluationReport report) {
        LinearLayout container = findViewById(R.id.criteriaContainer);
        for (EvaluationReport.Item item : report.itens) {
            StringBuilder evidence = new StringBuilder();
            if (item.evidencias != null && !item.evidencias.isEmpty()) {
                evidence.append(getString(R.string.result_evidence)).append(":");
                for (String e : item.evidencias) evidence.append("\n“").append(e).append("”");
            }
            addCriterion(container, item.nome, item.nota, item.justificativa, evidence.toString());
        }
        addCriterion(container, getString(R.string.result_holistic), report.notaHolistica, report.justificativaHolistica, "");
    }

    private void addCriterion(LinearLayout container, String name, Double score, String justification, String evidence) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_criterion, container, false);
        ((TextView) row.findViewById(R.id.tvName)).setText(name);
        ((TextView) row.findViewById(R.id.tvScore)).setText(
                score != null ? Formatters.score(score, "") + "/5" : getString(R.string.result_not_rated));
        ((ProgressBar) row.findViewById(R.id.bar)).setProgress(score != null ? (int) Math.round(score / 5.0 * 100) : 0);

        TextView tvJustification = row.findViewById(R.id.tvJustification);
        TextView tvEvidence = row.findViewById(R.id.tvEvidence);
        tvJustification.setText(justification != null ? justification : "");
        tvEvidence.setText(evidence);
        tvEvidence.setVisibility(evidence.isEmpty() ? View.GONE : View.VISIBLE);

        View details = row.findViewById(R.id.details);
        row.setOnClickListener(v -> details.setVisibility(details.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        container.addView(row);
    }

    private void bindFeedback(EvaluationReport report) {
        LinearLayout container = findViewById(R.id.feedbackContainer);
        addSection(container, R.string.result_strengths, report.feedback.pontosFortes);
        addSection(container, R.string.result_improve, report.feedback.pontosAMelhorar);
        addSection(container, R.string.result_study, report.feedback.sugestoesEstudo);
    }

    private void addSection(LinearLayout container, int titleRes, List<String> items) {
        if (items == null || items.isEmpty()) return;
        TextView title = text(getString(titleRes), 14, R.color.primary, true);
        title.setPadding(0, dp(14), 0, dp(2));
        container.addView(title);
        for (String item : items) {
            TextView line = text("• " + item, 15, R.color.navy, false);
            line.setPadding(0, dp(3), 0, dp(3));
            container.addView(line);
        }
    }

    private void bindFooter(EvaluationReport report) {
        StringBuilder footer = new StringBuilder();
        if (report.confianca != null) {
            footer.append(getString(R.string.result_confidence)).append(": ").append(report.confianca).append("\n\n");
        }
        if (!report.limitacoes.isEmpty()) {
            footer.append(getString(R.string.result_limits)).append(":");
            for (String limit : report.limitacoes) footer.append("\n• ").append(limit);
            footer.append("\n\n");
        }
        if (report.aviso != null) footer.append(report.aviso);
        ((TextView) findViewById(R.id.tvFooter)).setText(footer.toString().trim());
    }

    private TextView text(String value, int sp, int colorRes, boolean bold) {
        TextView view = new TextView(this);
        view.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(ContextCompat.getColor(this, colorRes));
        if (bold) view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
