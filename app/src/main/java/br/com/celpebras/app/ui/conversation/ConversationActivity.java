package br.com.celpebras.app.ui.conversation;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.PracticeHistory;
import br.com.celpebras.app.session.ConversationSession.Phase;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.login.AuthGuard;
import br.com.celpebras.app.ui.nav.BottomNav;
import br.com.celpebras.app.ui.result.ResultActivity;
import br.com.celpebras.app.util.Formatters;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class ConversationActivity extends AppCompatActivity {
    private static final long TICK_MS = 50;

    private static final String EXTRA_GUEST = "guest";

    /** Abre a conversa no modo visitante: a avaliação é mostrada no final, mas não é guardada. */
    public static Intent guestIntent(Context context) {
        return new Intent(context, ConversationActivity.class).putExtra(EXTRA_GUEST, true);
    }

    private boolean guest;
    private ConversationViewModel viewModel;
    private ActivityResultLauncher<String> micPermission;

    private OrbView orb;
    private TextView tvTimer;
    private TextView tvAgent;
    private TextView tvStatus;
    private TextView tvAgentName;
    private TextView tvAgentTagline;
    private boolean landscape;
    private ProgressBar progress;
    private ScrollView scroll;
    private MaterialButton btnMain;
    private MaterialButton btnDiscard;
    private MaterialButton btnMute;
    private MaterialButton btnPause;
    private View controls;
    private View micCard;
    private MicLevelView micLevel;
    private TextView tvMicLabel;
    private LibrasOverlay libras;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateTimerAndOrb();
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        guest = getIntent().getBooleanExtra(EXTRA_GUEST, false);
        if (!guest && AuthGuard.redirectIfSignedOut(this)) return;
        setContentView(R.layout.activity_conversation);
        SystemBars.applyPadding(findViewById(R.id.root));
        View bottomNav = findViewById(R.id.bottomNav);
        if (guest && bottomNav != null) bottomNav.setVisibility(View.GONE); // visitante não tem Início nem Feedback

        orb = findViewById(R.id.orb);
        tvTimer = findViewById(R.id.tvTimer);
        tvAgent = findViewById(R.id.tvAgent);
        tvStatus = findViewById(R.id.tvStatus);
        tvAgentName = findViewById(R.id.tvAgentName); // não existe no layout horizontal
        tvAgentTagline = findViewById(R.id.tvAgentTagline);
        landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        progress = findViewById(R.id.progress);
        scroll = findViewById(R.id.scroll);
        btnMain = findViewById(R.id.btnMain);
        btnDiscard = findViewById(R.id.btnDiscard);
        btnMute = findViewById(R.id.btnMute);
        btnPause = findViewById(R.id.btnPause);
        controls = findViewById(R.id.controls);
        micCard = findViewById(R.id.micCard);
        micLevel = findViewById(R.id.micLevel);
        tvMicLabel = findViewById(R.id.tvMicLabel);

        libras = new LibrasOverlay(this);
        viewModel = new ViewModelProvider(this).get(ConversationViewModel.class);

        micPermission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) {
                viewModel.start();
            } else {
                showError(getString(R.string.mic_permission_needed));
            }
        });

        btnMain.setOnClickListener(v -> onMainClicked());
        btnDiscard.setOnClickListener(v -> viewModel.abort());
        btnMute.setOnClickListener(v -> viewModel.toggleMute());
        btnPause.setOnClickListener(v -> viewModel.togglePause());
        findViewById(R.id.btnBack).setOnClickListener(v -> onBackRequested());
        BottomNav.setup(this, BottomNav.Tab.ORAL, tab -> {
            if (tab != BottomNav.Tab.ORAL) requestExit(() -> BottomNav.go(this, tab));
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onBackRequested();
            }
        });

        viewModel.getState().observe(this, this::render);
        viewModel.getReport().observe(this, json -> {
            if (json != null) {
                viewModel.consumeReport();
                if (!guest) PracticeHistory.get(this).add(json); // visitante: avaliação descartada
                startActivity(ResultActivity.intent(this, json, guest));
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        libras.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        libras.onResume();
    }

    @Override
    protected void onDestroy() {
        libras.destroy();
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        handler.post(ticker);
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(ticker);
        if (isChangingConfigurations()) return;
        // sem serviço em primeiro plano, o Android corta o microfone em segundo plano
        Phase phase = viewModel.getPhase();
        if (phase == Phase.LIVE || phase == Phase.RECONNECTING) {
            Toast.makeText(this, R.string.status_left_app, Toast.LENGTH_LONG).show();
            viewModel.finish();
        } else if (phase == Phase.PREPARING || phase == Phase.CONNECTING) {
            viewModel.abort();
        }
    }

    private void onMainClicked() {
        switch (viewModel.getPhase()) {
            case IDLE:
            case ERROR:
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
                    viewModel.start();
                } else {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO);
                }
                break;
            case PREPARING:
            case CONNECTING:
                viewModel.abort();
                break;
            case LIVE:
            case RECONNECTING:
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.dialog_finish_title)
                        .setMessage(R.string.dialog_finish_message)
                        .setPositiveButton(R.string.dialog_finish_yes, (d, w) -> viewModel.finish())
                        .setNeutralButton(R.string.dialog_finish_no_eval, (d, w) -> viewModel.finishWithoutEvaluation())
                        .setNegativeButton(R.string.dialog_keep, null)
                        .show();
                break;
            case EVAL_FAILED:
                viewModel.retryEvaluation();
                break;
            default:
                break;
        }
    }

    private void onBackRequested() {
        requestExit(this::finish);
    }

    /** Encerra a conversa (pedindo confirmação se houver uma em andamento) e então executa {@code afterExit}. */
    private void requestExit(Runnable afterExit) {
        Phase phase = viewModel.getPhase();
        if (phase == Phase.LIVE || phase == Phase.RECONNECTING || phase == Phase.EVALUATING
                || phase == Phase.EVAL_FAILED || phase == Phase.FINISHING) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.dialog_exit_title)
                    .setMessage(R.string.dialog_exit_message)
                    .setPositiveButton(R.string.dialog_exit_yes, (d, w) -> {
                        viewModel.abort();
                        afterExit.run();
                    })
                    .setNegativeButton(R.string.dialog_keep, null)
                    .show();
        } else {
            viewModel.abort();
            afterExit.run();
        }
    }

    private void render(ConversationViewModel.UiState state) {
        renderTexts(state);
        renderStatusAndButtons(state);
        boolean busy = state.phase != Phase.IDLE && state.phase != Phase.ERROR && state.phase != Phase.EVAL_FAILED;
        if (busy) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void renderTexts(ConversationViewModel.UiState state) {
        boolean noAgent = state.agentText == null || state.agentText.isEmpty();
        tvAgent.setText(noAgent ? getString(R.string.agent_placeholder) : state.agentText);
        libras.onAgentText(noAgent ? "" : state.agentText);

        if (state.phase == Phase.LIVE && !noAgent) {
            scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void renderStatusAndButtons(ConversationViewModel.UiState state) {
            boolean showIntro = !landscape && (state.phase == Phase.IDLE || state.phase == Phase.ERROR);
        int introVisibility = showIntro ? View.VISIBLE : View.GONE;
        if (tvAgentName != null) tvAgentName.setVisibility(introVisibility);
        if (tvAgentTagline != null) tvAgentTagline.setVisibility(introVisibility);
        int statusRes;
        boolean error = false;
        boolean showProgress = false;
        boolean discardVisible = false;
        int buttonText;
        boolean amber = false;
        boolean enabled = true;

        switch (state.phase) {
            case PREPARING:
                statusRes = R.string.status_preparing;
                showProgress = true;
                buttonText = R.string.btn_cancel;
                break;
            case CONNECTING:
                statusRes = R.string.status_connecting;
                showProgress = true;
                buttonText = R.string.btn_cancel;
                break;
            case LIVE:
                statusRes = R.string.status_live;
                buttonText = R.string.btn_finish;
                amber = true;
                break;
            case RECONNECTING:
                statusRes = R.string.status_reconnecting;
                showProgress = true;
                buttonText = R.string.btn_finish;
                amber = true;
                break;
            case FINISHING:
                statusRes = R.string.status_finishing;
                showProgress = true;
                buttonText = R.string.btn_evaluating;
                enabled = false;
                break;
            case EVALUATING:
                statusRes = R.string.status_evaluating;
                showProgress = true;
                buttonText = R.string.btn_evaluating;
                enabled = false;
                break;
            case EVAL_FAILED:
                statusRes = 0;
                error = true;
                discardVisible = true;
                buttonText = R.string.btn_retry_eval;
                break;
            case ERROR:
                statusRes = 0;
                error = true;
                buttonText = R.string.btn_start;
                break;
            case IDLE:
            default:
                statusRes = showIntro ? R.string.status_idle : 0;
                buttonText = R.string.btn_start;
                break;
        }

        boolean live = state.phase == Phase.LIVE || state.phase == Phase.RECONNECTING;
        boolean paused = live && viewModel.isPaused();
        boolean muted = live && viewModel.isMuted();
        controls.setVisibility(live ? View.VISIBLE : View.GONE);
        if (micCard != null) micCard.setVisibility(live ? View.VISIBLE : View.GONE);
        if (micLevel != null) micLevel.setMuted(muted || paused);
        if (tvMicLabel != null) tvMicLabel.setText(muted ? R.string.mic_label_muted : R.string.mic_label);
        btnMute.setText(muted ? R.string.ctl_unmute : R.string.ctl_mute);
        btnPause.setText(paused ? R.string.ctl_resume : R.string.ctl_pause);
        btnMute.setEnabled(!paused);
        if (paused) statusRes = R.string.status_paused;
        else if (muted) statusRes = R.string.status_muted;

        String text = statusRes != 0 ? getString(statusRes) : "";
        if (state.message != null && !state.message.isEmpty()) {
            text = text.isEmpty() ? state.message : text + "\n" + state.message;
        }
        if (error) {
            showError(text);
        } else {
            tvStatus.setText(text);
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        }

        tvStatus.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        progress.setVisibility(showProgress ? View.VISIBLE : View.GONE);
        btnDiscard.setVisibility(discardVisible ? View.VISIBLE : View.GONE);
        btnMain.setText(buttonText);
        btnMain.setEnabled(enabled);
        btnMain.setBackgroundTintList(AppCompatResources.getColorStateList(this, amber ? R.color.btn_amber_bg : R.color.btn_primary_bg));
        btnMain.setTextColor(AppCompatResources.getColorStateList(this, amber ? R.color.btn_amber_text : R.color.btn_primary_text));
    }

    private void showError(String message) {
        tvStatus.setText(message);
        tvStatus.setTextColor(ContextCompat.getColor(this, R.color.error));
    }

    private void updateTimerAndOrb() {
        Phase phase = viewModel.getPhase();
        long elapsed = viewModel.getElapsedSeconds();
        int goal = viewModel.getGoalMinutes();
        String clock = Formatters.clock(elapsed);
        tvTimer.setText(elapsed >= goal * 60L
                ? getString(R.string.timer_goal_reached, clock, goal)
                : getString(R.string.timer_format, clock, goal));
        orb.setLevel(phase == Phase.LIVE ? viewModel.getOutputLevel() : 0f);
        if (micLevel != null) micLevel.setLevel(phase == Phase.LIVE ? viewModel.getInputLevel() : 0f);
    }
}