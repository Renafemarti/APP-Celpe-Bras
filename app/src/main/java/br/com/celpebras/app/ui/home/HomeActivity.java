package br.com.celpebras.app.ui.home;

import android.os.Bundle;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.PracticeHistory;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.nav.BottomNav;

public final class HomeActivity extends AppCompatActivity {
    private TextView tvProgress;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        SystemBars.applyPadding(findViewById(R.id.root));

        tvProgress = findViewById(R.id.tvProgress);
        progressBar = findViewById(R.id.progressBar);

        BottomNav.setup(this, BottomNav.Tab.HOME);
        findViewById(R.id.cardOral).setOnClickListener(v -> BottomNav.go(this, BottomNav.Tab.ORAL));
        findViewById(R.id.cardFeedback).setOnClickListener(v -> BottomNav.go(this, BottomNav.Tab.FEEDBACK));
        // "Meu progresso" ainda não tem tela no design
        findViewById(R.id.cardProgress).setOnClickListener(v ->
                Toast.makeText(this, R.string.coming_soon, Toast.LENGTH_SHORT).show());
    }

    @Override
    protected void onResume() {
        super.onResume();
        int percent = PracticeHistory.get(this).progressPercent();
        tvProgress.setText(getString(R.string.home_progress_percent, percent));
        progressBar.setProgress(percent);
    }
}
