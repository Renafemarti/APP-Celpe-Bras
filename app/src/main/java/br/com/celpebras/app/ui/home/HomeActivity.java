package br.com.celpebras.app.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import br.com.celpebras.app.R;
import br.com.celpebras.app.ui.HistoryActivity;
import br.com.celpebras.app.ui.ProfileActivity;
import br.com.celpebras.app.ui.conversation.ConversationActivity;
import com.google.android.material.button.MaterialButton;

public final class HomeActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        MaterialButton btnStartOral = findViewById(R.id.btnStartOral);
        if (btnStartOral != null) {
            btnStartOral.setOnClickListener(v -> {
                Toast.makeText(this, "Iniciando simulação oral...", Toast.LENGTH_SHORT).show();
                startActivity(ConversationActivity.intent(this, true));
            });
        }

        MaterialButton btnStartSimulation = findViewById(R.id.btnStartSimulation);
        if (btnStartSimulation != null) {
            btnStartSimulation.setOnClickListener(v -> {
                Toast.makeText(this, "Iniciando simulação oficial...", Toast.LENGTH_SHORT).show();
                startActivity(ConversationActivity.intent(this, true));
            });
        }

        MaterialButton btnHistory = findViewById(R.id.btnHistory);
        if (btnHistory != null) {
            btnHistory.setOnClickListener(v -> {
                Toast.makeText(this, "Abrindo histórico de práticas...", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(this, HistoryActivity.class));
            });
        }

        MaterialButton btnProfile = findViewById(R.id.btnProfile);
        if (btnProfile != null) {
            btnProfile.setOnClickListener(v -> {
                Toast.makeText(this, "Abrindo perfil...", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(this, ProfileActivity.class));
            });
        }

        View navInicio = findViewById(R.id.navInicio);
        View navOral = findViewById(R.id.navOral);
        View navFeedback = findViewById(R.id.navFeedback);

        if (navInicio != null) {
            navInicio.setOnClickListener(v -> {
                Toast.makeText(this, "Você já está na página inicial.", Toast.LENGTH_SHORT).show();
            });
        }
        if (navOral != null) {
            navOral.setOnClickListener(v -> {
                Toast.makeText(this, "Abrindo prática oral...", Toast.LENGTH_SHORT).show();
                startActivity(ConversationActivity.intent(this, true));
            });
        }
        if (navFeedback != null) {
            navFeedback.setOnClickListener(v -> {
                Toast.makeText(this, "Complete uma prática oral para ver o feedback.", Toast.LENGTH_SHORT).show();
            });
        }
    }
}
