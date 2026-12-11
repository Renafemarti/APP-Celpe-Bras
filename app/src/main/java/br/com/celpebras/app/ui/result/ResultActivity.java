package br.com.celpebras.app.ui.result;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.model.EvaluationReport;
import br.com.celpebras.app.util.Formatters;
import br.com.celpebras.app.ui.conversation.ConversationActivity;

public final class ResultActivity extends AppCompatActivity {
    private static final String EXTRA_REPORT = "report_json";

    public static Intent intent(Context context, String reportJson) {
        return new Intent(context, ResultActivity.class).putExtra(EXTRA_REPORT, reportJson);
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

        ImageButton btnVoltarResultado = findViewById(R.id.btnVoltarResultado);
        if (btnVoltarResultado != null) {
            btnVoltarResultado.setOnClickListener(v -> finish());
        }

        Button btnPraticarNovamente = findViewById(R.id.btnPraticarNovamente);
        if (btnPraticarNovamente != null) {
            btnPraticarNovamente.setOnClickListener(v -> {
                startActivity(ConversationActivity.intent(this, true));
                finish();
            });
        }

        TextView tvPontuacao = findViewById(R.id.tvPontuacao);
        if (tvPontuacao != null) {
            tvPontuacao.setText(Formatters.score(report.notaFinal, "–"));
        }

        TextView tvPontosFortes = findViewById(R.id.tvPontosFortes);
        if (tvPontosFortes != null && report.feedback != null && report.feedback.pontosFortes != null) {
            tvPontosFortes.setText(String.join("\n", report.feedback.pontosFortes));
        }

        TextView tvParaPraticar = findViewById(R.id.tvParaPraticar);
        if (tvParaPraticar != null && report.feedback != null && report.feedback.sugestoesEstudo != null) {
            tvParaPraticar.setText(String.join("\n", report.feedback.sugestoesEstudo));
        }
    }
}
