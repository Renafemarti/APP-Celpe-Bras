package br.com.celpebras.app.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;

import com.google.android.material.textfield.TextInputEditText;

public final class StudentsActivity extends AppCompatActivity {

    private LinearLayout studentsContainer;
    private TextView tvStudentsCount;
    private TextView tvEmptyStudents;

    private TextInputEditText etSearchStudent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_students);

        studentsContainer = findViewById(R.id.studentsContainer);
        tvStudentsCount = findViewById(R.id.tvStudentsCount);
        tvEmptyStudents = findViewById(R.id.tvEmptyStudents);
        etSearchStudent = findViewById(R.id.etSearchStudent);

        findViewById(R.id.btnBackProfessor).setOnClickListener(v -> finish());

        etSearchStudent.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                atualizarLista();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        atualizarLista();
    }

    private void atualizarLista() {

        studentsContainer.removeAllViews();

        String busca = etSearchStudent.getText() != null
                ? etSearchStudent.getText().toString().trim()
                : "";

        tvStudentsCount.setText("Alunos cadastrados: 0");

        tvEmptyStudents.setText(
                busca.isEmpty()
                        ? "Nenhum aluno vinculado ainda."
                        : "Nenhum aluno encontrado."
        );

        tvEmptyStudents.setVisibility(TextView.VISIBLE);
    }
}
