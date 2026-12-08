package br.com.celpebras.app.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;
import br.com.celpebras.app.data.local.HistoryPreferences;
import br.com.celpebras.app.ui.result.ResultActivity;

import com.google.android.material.card.MaterialCardView;

import org.json.JSONObject;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class HistoryActivity extends AppCompatActivity {

    private LinearLayout historyContainer;

    private TextView tvEmptyHistory;
    private TextView tvTotalSimulations;
    private TextView tvAverageScore;
    private TextView tvLastScore;
    private TextView tvEvolution;

    private ScoreChartView scoreChart;

    private final List<Double> scores = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_history);

        historyContainer = findViewById(R.id.historyContainer);

        tvEmptyHistory = findViewById(R.id.tvEmptyHistory);
        tvTotalSimulations = findViewById(R.id.tvTotalSimulations);
        tvAverageScore = findViewById(R.id.tvAverageScore);
        tvLastScore = findViewById(R.id.tvLastScore);
        tvEvolution = findViewById(R.id.tvEvolution);
        scoreChart = findViewById(R.id.scoreChart);

        findViewById(R.id.btnBackHome).setOnClickListener(v -> finish());

        carregarHistorico();
    }

    private void carregarHistorico() {

        historyContainer.removeAllViews();
        scores.clear();

        List<String> reports = HistoryPreferences.carregar(this);

        tvTotalSimulations.setText(String.valueOf(reports.size()));

        if (reports.isEmpty()) {

            tvEmptyHistory.setVisibility(View.VISIBLE);

            tvAverageScore.setText("–");
            tvLastScore.setText("–");
            tvEvolution.setText("Sem dados");

            return;
        }

        tvEmptyHistory.setVisibility(View.GONE);

        for (int i = 0; i < reports.size(); i++) {

            String reportJson = reports.get(i);

            long timestamp = HistoryPreferences.obterData(this, i);

            adicionarItem(reportJson, timestamp);

            try {

                JSONObject report = new JSONObject(reportJson);

                if (report.has("nota_final")
                        && !report.isNull("nota_final")) {

                    double nota = report.optDouble("nota_final", -1);

                    if (nota >= 0) {
                        scores.add(nota);
                    }
                }

            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        atualizarEstatisticas();
    }

    private void atualizarEstatisticas() {

        if (scores.isEmpty()) {

            tvAverageScore.setText("–");
            tvLastScore.setText("–");
            tvEvolution.setText("Sem notas");

            scoreChart.setScores(scores);

            return;
        }

        double soma = 0;

        for (double nota : scores) {
            soma += nota;
        }

        double media = soma / scores.size();

        tvAverageScore.setText(formatarNota(media) + "/5");

        double ultimaNota = scores.get(0);

        tvLastScore.setText(formatarNota(ultimaNota) + "/5");

        if (scores.size() < 2) {

            tvEvolution.setText("Primeira avaliação");

            scoreChart.setScores(scores);

            return;
        }

        double notaAnterior = scores.get(1);

        double diferenca = ultimaNota - notaAnterior;

        if (diferenca > 0) {

            tvEvolution.setText(
                    "↑ +" + formatarNota(diferenca) + " pontos"
            );

        } else if (diferenca < 0) {

            tvEvolution.setText(
                    "↓ " + formatarNota(Math.abs(diferenca)) + " pontos"
            );

        } else {

            tvEvolution.setText("Sem alteração");

        }

        scoreChart.setScores(scores);
    }



    private void adicionarItem(String reportJson, long timestamp) {

        try {

            JSONObject report = new JSONObject(reportJson);

            String nota = report.has("nota_final")
                    && !report.isNull("nota_final")
                    ? formatarNota(report.optDouble("nota_final", 0))
                    : "–";

            String nivel = report.optString(
                    "nivel",
                    "Não informado"
            );

            String tema = "Simulação oral";

            JSONObject contexto = report.optJSONObject("contexto");

            if (contexto != null) {

                tema = contexto.optString(
                        "tema",
                        "Simulação oral"
                );
            }

            String data = new SimpleDateFormat(
                    "dd/MM/yyyy 'às' HH:mm",
                    new Locale("pt", "BR")
            ).format(new Date(timestamp));

            MaterialCardView card = new MaterialCardView(this);

            LinearLayout.LayoutParams cardParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            cardParams.bottomMargin = dp(14);

            card.setLayoutParams(cardParams);
            card.setRadius(dp(16));
            card.setCardElevation(dp(3));
            card.setClickable(true);
            card.setFocusable(true);

            LinearLayout content = new LinearLayout(this);

            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(dp(18), dp(18), dp(18), dp(18));

            TextView tvTheme = criarTexto(tema, 17, true);

            TextView tvScore = criarTexto(
                    "Nota final: " + nota + "/5",
                    15,
                    true
            );

            TextView tvLevel = criarTexto(
                    "Nível: " + nivel,
                    14,
                    false
            );

            TextView tvDate = criarTexto(
                    data,
                    13,
                    false
            );

            content.addView(tvTheme);
            content.addView(tvScore);
            content.addView(tvLevel);
            content.addView(tvDate);

            card.addView(content);

            card.setOnClickListener(v -> {

                startActivity(
                        ResultActivity.intent(this, reportJson)
                );

            });

            historyContainer.addView(card);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private TextView criarTexto(
            String texto,
            int tamanho,
            boolean negrito
    ) {

        TextView textView = new TextView(this);

        textView.setText(texto);
        textView.setTextSize(tamanho);

        textView.setTextColor(
                getColor(R.color.navy)
        );

        if (negrito) {

            textView.setTypeface(
                    null,
                    android.graphics.Typeface.BOLD
            );
        }

        textView.setPadding(0, dp(3), 0, dp(3));

        return textView;
    }

    private String formatarNota(double nota) {

        DecimalFormatSymbols simbolos =
                new DecimalFormatSymbols(new Locale("pt", "BR"));

        simbolos.setDecimalSeparator(',');

        DecimalFormat formato = new DecimalFormat(
                "0.0",
                simbolos
        );

        return formato.format(nota);
    }

    private int dp(int valor) {

        return (int) (
                valor * getResources().getDisplayMetrics().density
        );
    }
}
