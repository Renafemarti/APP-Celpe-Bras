package br.com.celpebras.app.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;
import br.com.celpebras.app.data.local.HistoryPreferences;

import org.json.JSONObject;

import java.util.List;

import java.util.Locale;

public final class ProfileActivity extends AppCompatActivity {

    private TextView tvProfileName;
    private TextView tvProfileEmail;
    private TextView tvProfileType;
    private TextView tvProfileSimulations;
    private TextView tvProfileAverage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_profile);

        tvProfileName = findViewById(R.id.tvProfileName);
        tvProfileEmail = findViewById(R.id.tvProfileEmail);
        tvProfileType = findViewById(R.id.tvProfileType);
        tvProfileSimulations = findViewById(R.id.tvProfileSimulations);
        tvProfileAverage = findViewById(R.id.tvProfileAverage);

        findViewById(R.id.btnProfileHistory).setOnClickListener(v -> {
            startActivity(new Intent(this, HistoryActivity.class));
        });

        findViewById(R.id.btnProfileLogout).setOnClickListener(v -> sairDaConta());

        carregarPerfil();
    }

    @Override
    protected void onResume() {
        super.onResume();
        atualizarDesempenho();
    }

    private void carregarPerfil() {

        SharedPreferences preferences = getSharedPreferences(
                "celpebras_usuario",
                MODE_PRIVATE
        );

        String nome = preferences.getString("nome", "Aluno");
        String email = preferences.getString("email", "E-mail não informado");
        String tipo = preferences.getString("tipo_conta", "aluno");

        tvProfileName.setText(nome);
        tvProfileEmail.setText(email);

        if ("professor".equals(tipo)) {
            tvProfileType.setText("Professor");
        } else {
            tvProfileType.setText("Aluno");
        }
    }

    private void atualizarDesempenho() {

        List<String> historico = HistoryPreferences.carregar(this);

        int quantidade = 0;
        double soma = 0;

        for (String json : historico) {

            try {
                JSONObject objeto = new JSONObject(json);

                double nota = objeto.optDouble("nota_final", -1);

                if (nota >= 0) {
                    soma += nota;
                    quantidade++;
                }

            } catch (Exception e) {
                // Ignora registros que não possam ser interpretados.
            }
        }

        tvProfileSimulations.setText(
                String.valueOf(historico.size())
        );

        if (quantidade > 0) {

            double media = soma / quantidade;

            tvProfileAverage.setText(
                    String.format(Locale.getDefault(), "%.2f / 5,00", media)
            );

        } else {
            tvProfileAverage.setText("–");
        }
    }

    private void sairDaConta() {

        SharedPreferences preferences = getSharedPreferences(
                "celpebras_usuario",
                MODE_PRIVATE
        );

        preferences.edit()
                .clear()
                .apply();

        Intent intent = new Intent(this, LoginActivity.class);

        intent.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);
        finish();
    }
}
