package br.com.celpebras.app.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;

public final class ProfessorActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_professor);

        // Abrir lista de alunos.
        findViewById(R.id.btnStudents).setOnClickListener(v -> {
            startActivity(
                    new Intent(this, StudentsActivity.class)
            );
        });

        // Abrir resultados dos alunos.
        findViewById(R.id.btnResults).setOnClickListener(v -> {
            startActivity(
                    new Intent(this, TeacherResultsActivity.class)
            );
        });

        // Encerrar sessão.
        findViewById(R.id.btnLogout).setOnClickListener(v -> {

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
        });
    }
}