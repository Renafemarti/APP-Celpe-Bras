package br.com.celpebras.app.ui;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;
import br.com.celpebras.app.ui.conversation.ConversationActivity;

import com.google.android.material.button.MaterialButton;

public final class HomeActivity extends AppCompatActivity {

    private MaterialButton btnStartSimulation;
    private MaterialButton btnHistory;
    private MaterialButton btnProfile;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_home);

        btnStartSimulation = findViewById(R.id.btnStartSimulation);
        btnHistory = findViewById(R.id.btnHistory);
        btnProfile = findViewById(R.id.btnProfile);

        // Iniciar simulação oral.
        btnStartSimulation.setOnClickListener(v -> {
            startActivity(
                    ConversationActivity.intent(this, true)
            );
        });

        // Abrir histórico.
        btnHistory.setOnClickListener(v -> {
            startActivity(
                    new Intent(this, HistoryActivity.class)
            );
        });

        // Abrir perfil do aluno.
        btnProfile.setOnClickListener(v -> {
            startActivity(
                    new Intent(this, ProfileActivity.class)
            );
        });
    }
}
