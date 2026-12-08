package br.com.celpebras.app.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;

import com.google.android.material.textfield.TextInputEditText;

public final class TeacherResultsActivity extends AppCompatActivity {

    private LinearLayout resultsContainer;
    private TextView tvResultsCount;
    private TextView tvEmptyResults;
    private TextInputEditText etSearchResult;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_teacher_results);

        resultsContainer = findViewById(R.id.resultsContainer);
        tvResultsCount = findViewById(R.id.tvResultsCount);
        tvEmptyResults = findViewById(R.id.tvEmptyResults);
        etSearchResult = findViewById(R.id.etSearchResult);

        findViewById(R.id.btnBackTeacherResults)
                .setOnClickListener(v -> finish());

        etSearchResult.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                atualizarResultados();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        atualizarResultados();
    }

    private void atualizarResultados() {

        resultsContainer.removeAllViews();

        String busca = etSearchResult.getText() != null
                ? etSearchResult.getText().toString().trim()
                : "";

        tvResultsCount.setText("Avaliações encontradas: 0");

        tvEmptyResults.setText(
                busca.isEmpty()
                        ? "Ainda não existem avaliações vinculadas aos alunos."
                        : "Nenhum resultado encontrado."
        );

        tvEmptyResults.setVisibility(TextView.VISIBLE);
    }
}
