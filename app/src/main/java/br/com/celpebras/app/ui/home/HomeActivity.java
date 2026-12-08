package br.com.celpebras.app.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import br.com.celpebras.app.R;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.conversation.ConversationActivity;
import br.com.celpebras.app.ui.result.ResultActivity;
import com.google.android.material.button.MaterialButton;

public final class HomeActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        SystemBars.applyPadding(findViewById(R.id.root));

        MaterialButton btnStartOral = findViewById(R.id.btnStartOral);
        btnStartOral.setOnClickListener(v -> {
            startActivity(new Intent(this, ConversationActivity.class));
        });

        View navHome = findViewById(R.id.navHome);
        View navOral = findViewById(R.id.navOral);
        View navFeedback = findViewById(R.id.navFeedback);

        navHome.setOnClickListener(v -> {
            // Já está na home
        });
        navOral.setOnClickListener(v -> {
            startActivity(new Intent(this, ConversationActivity.class));
        });
        navFeedback.setOnClickListener(v -> {
            Toast.makeText(this, "Complete uma prática oral para ver o feedback.", Toast.LENGTH_SHORT).show();
        });
    }
}
