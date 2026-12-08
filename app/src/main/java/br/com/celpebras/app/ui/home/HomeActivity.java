package br.com.celpebras.app.ui.home;

import android.os.Bundle;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.HistorySync;
import br.com.celpebras.app.data.PracticeHistory;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.login.AuthGuard;
import br.com.celpebras.app.ui.nav.BottomNav;

public final class HomeActivity extends AppCompatActivity {
    private TextView tvProgress;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        if (AuthGuard.redirectIfSignedOut(this)) return;
        setContentView(R.layout.activity_home);
        SystemBars.applyPadding(findViewById(R.id.root));

        tvProgress = findViewById(R.id.tvProgress);
        progressBar = findViewById(R.id.progressBar);

        findViewById(R.id.btnLogout).setOnClickListener(v -> AuthGuard.signOut(this));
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
        if (tvProgress == null) return; // sem sessão: já foi redirecionado ao login
        bindProgress();
        HistorySync.refresh(this, this::bindProgress);
    }

    private void bindProgress() {
        int percent = PracticeHistory.get(this).progressPercent();
        tvProgress.setText(getString(R.string.home_progress_percent, percent));
        progressBar.setProgress(percent);
    }
}
