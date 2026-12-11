package br.com.celpebras.app.ui.conversation;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import br.com.celpebras.app.R;
import br.com.celpebras.app.session.ConversationSession.Phase;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.result.ResultActivity;

public final class ConversationActivity extends AppCompatActivity {
    private static final String EXTRA_AUTO_START = "auto_start";

    public static Intent intent(Context context, boolean autoStart) {
        return new Intent(context, ConversationActivity.class)
                .putExtra(EXTRA_AUTO_START, autoStart);
    }

    private ConversationViewModel viewModel;
    private ActivityResultLauncher<String> micPermission;

    private TextView tvMensagemAgente;
    private TextView tvRespostaUsuario;
    private TextView tvSpeechState;
    private Button btnComecarFalar;
    private Button btnPararFalar;
    private ImageButton btnPausar;
    private ImageButton btnRepetir;
    private ImageButton btnDigitar;
    private ImageButton btnVoltar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_conversation);

        tvMensagemAgente = findViewById(R.id.tvMensagemAgente);
        //tvRespostaUsuario = findViewById(R.id.tvRespostaUsuario);
        tvSpeechState = findViewById(R.id.tvSpeechState);
        btnComecarFalar = findViewById(R.id.btnComecarFalar);
        btnPararFalar = findViewById(R.id.btnPararFalar);
        btnPausar = findViewById(R.id.btnPausar);
        btnRepetir = findViewById(R.id.btnRepetir);
        //btnDigitar = findViewById(R.id.btnDigitar);
        btnVoltar = findViewById(R.id.btnVoltar);

        viewModel = new ViewModelProvider(this).get(ConversationViewModel.class);

        if (btnVoltar != null) {
            btnVoltar.setOnClickListener(v -> finish());
        }

        if (btnPausar != null) {
            btnPausar.setOnClickListener(v -> {
                viewModel.pause();
                Toast.makeText(this, "Conversa pausada", Toast.LENGTH_SHORT).show();
            });
        }

        if (btnRepetir != null) {
            btnRepetir.setOnClickListener(v -> {
                viewModel.repeatLast();
                Toast.makeText(this, "Solicitando repetição...", Toast.LENGTH_SHORT).show();
            });
        }

        if (btnDigitar != null) {
            btnDigitar.setOnClickListener(v -> {
                Toast.makeText(this, "Modo de digitação", Toast.LENGTH_SHORT).show();
            });
        }

        micPermission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) {
                viewModel.start();
            } else {
                Toast.makeText(this, R.string.mic_permission_needed, Toast.LENGTH_LONG).show();
            }
        });

        if (btnComecarFalar != null) {
            btnComecarFalar.setOnClickListener(v -> onMainClicked());
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish();
            }
        });

        viewModel.getState().observe(this, this::render);
        viewModel.getReport().observe(this, json -> {
            if (json != null) {
                br.com.celpebras.app.data.local.HistoryPreferences.salvar(this, json);
                viewModel.consumeReport();
                startActivity(ResultActivity.intent(this, json));
                finish();
            }
        });

        if (getIntent().getBooleanExtra(EXTRA_AUTO_START, false)) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED) {
                viewModel.start();
            } else {
                micPermission.launch(Manifest.permission.RECORD_AUDIO);
            }
        }
    }

    private void onMainClicked() {
        Phase phase = viewModel.getPhase();
        if (phase == Phase.LIVE || phase == Phase.RECONNECTING) {
            viewModel.finish();
        } else {


            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED) {
                viewModel.start();
            } else {
                micPermission.launch(Manifest.permission.RECORD_AUDIO);
            }
        }
    }

    private void render(ConversationViewModel.UiState state) {
        if (state.agentText != null && !state.agentText.isEmpty() && tvMensagemAgente != null) {
            tvMensagemAgente.setText(state.agentText);
        }
        if (state.userText != null && !state.userText.isEmpty() && tvRespostaUsuario != null) {
            tvRespostaUsuario.setText(state.userText);
        }
        if (btnComecarFalar != null) {
            boolean active = state.phase == Phase.LIVE || state.phase == Phase.RECONNECTING;
            btnComecarFalar.setText(active ? "Finalizar prática" : "🎙 Começar a falar");
        }
    }
}
