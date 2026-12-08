package br.com.celpebras.app.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.AuthStore;
import br.com.celpebras.app.data.HistorySync;
import br.com.celpebras.app.data.PracticeHistory;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.login.AuthGuard;
import br.com.celpebras.app.ui.nav.BottomNav;
import br.com.celpebras.app.ui.progress.ProgressActivity;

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

        TextView greeting = findViewById(R.id.tvGreeting);
        String name = AuthStore.get(this).name();
        if (name != null && !name.trim().isEmpty()) {
            greeting.setText(getString(R.string.home_greeting, name.trim().split("\\s+")[0]));
        }

        tvProgress = findViewById(R.id.tvProgress);
        progressBar = findViewById(R.id.progressBar);

        findViewById(R.id.btnLogout).setOnClickListener(v -> AuthGuard.signOut(this));
        BottomNav.setup(this, BottomNav.Tab.HOME);
        findViewById(R.id.cardOral).setOnClickListener(v -> BottomNav.go(this, BottomNav.Tab.ORAL));
        findViewById(R.id.cardFeedback).setOnClickListener(v -> BottomNav.go(this, BottomNav.Tab.FEEDBACK));
        findViewById(R.id.cardProgress).setOnClickListener(v ->
                startActivity(new Intent(this, ProgressActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tvProgress == null) return;
        bindProgress();
        HistorySync.refresh(this, this::bindProgress);
    }

    private void bindProgress() {
        int percent = PracticeHistory.get(this).progressPercent();
        tvProgress.setText(getString(R.string.home_progress_percent, percent));
        progressBar.setProgress(percent);
    }
}
