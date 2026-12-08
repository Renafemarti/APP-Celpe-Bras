package br.com.celpebras.app.ui.login;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.AuthStore;
import br.com.celpebras.app.data.SupabaseAuth;
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.conversation.ConversationActivity;
import br.com.celpebras.app.ui.home.HomeActivity;
import com.google.android.material.button.MaterialButton;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LoginActivity extends AppCompatActivity {
    private static final int MIN_PASSWORD = 8;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final SupabaseAuth auth = new SupabaseAuth();

    private EditText etEmail;
    private EditText etPassword;
    private TextView tvError;
    private TextView tvTitle;
    private TextView tvSubtitle;
    private TextView btnForgot;
    private TextView tvSwitchPrompt;
    private TextView btnSwitch;
    private TextView btnGuest;
    private MaterialButton btnSubmit;

    private boolean registerMode;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);

        if (AuthStore.get(this).isSignedIn()) {
            openHome();
            return;
        }

        setContentView(R.layout.activity_login);
        SystemBars.applyPaddingWithIme(findViewById(R.id.root));

        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        tvError = findViewById(R.id.tvError);
        tvTitle = findViewById(R.id.tvTitle);
        tvSubtitle = findViewById(R.id.tvSubtitle);
        btnForgot = findViewById(R.id.btnForgot);
        tvSwitchPrompt = findViewById(R.id.tvSwitchPrompt);
        btnSwitch = findViewById(R.id.btnSignUp);
        btnGuest = findViewById(R.id.btnGuest);
        btnSubmit = findViewById(R.id.btnLogin);

        btnSubmit.setOnClickListener(v -> submit());
        etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit();
                return true;
            }
            return false;
        });
        btnForgot.setOnClickListener(v -> Toast.makeText(this, R.string.coming_soon, Toast.LENGTH_SHORT).show());
        btnSwitch.setOnClickListener(v -> {
            if (busy) return;
            registerMode = !registerMode;
            tvError.setVisibility(View.GONE);
            applyMode();
        });
        btnGuest.setOnClickListener(v -> {
            if (busy) return;
            startActivity(ConversationActivity.guestIntent(this));
        });
        applyMode();
    }

    private void applyMode() {
        tvTitle.setText(registerMode ? R.string.login_title_register : R.string.login_title);
        tvSubtitle.setText(registerMode ? R.string.login_subtitle_register : R.string.login_subtitle);
        btnSubmit.setText(registerMode ? R.string.login_submit_register : R.string.login_submit);
        tvSwitchPrompt.setText(registerMode ? R.string.login_have_account : R.string.login_no_account);
        btnSwitch.setText(registerMode ? R.string.login_sign_in : R.string.login_sign_up);
        btnForgot.setVisibility(registerMode ? View.INVISIBLE : View.VISIBLE);
        etPassword.setAutofillHints(registerMode ? View.AUTOFILL_HINT_NEW_PASSWORD : View.AUTOFILL_HINT_PASSWORD);
    }

    private void submit() {
        if (busy) return;
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString();

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError(getString(R.string.login_error_email));
            etEmail.requestFocus();
            return;
        }
        if (password.isEmpty()) {
            showError(getString(R.string.login_error_password));
            etPassword.requestFocus();
            return;
        }
        if (registerMode && password.length() < MIN_PASSWORD) {
            showError(getString(R.string.login_error_password_short, MIN_PASSWORD));
            etPassword.requestFocus();
            return;
        }
        tvError.setVisibility(View.GONE);
        setBusy(true);

        final boolean register = registerMode;
        executor.execute(() -> {
            try {
                SupabaseAuth.Session session = register
                        ? auth.signUp(email, password)
                        : auth.signIn(email, password);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (session == null) {
                        setBusy(false);
                        registerMode = false;
                        applyMode();
                        Toast.makeText(this, R.string.login_confirm_email, Toast.LENGTH_LONG).show();
                        return;
                    }
                    AuthStore.get(this).signIn(session);
                    openHome();
                });
            } catch (IOException | RuntimeException e) {
                String message = e.getMessage() != null ? e.getMessage() : getString(R.string.login_error_generic);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBusy(false);
                    showError(message);
                });
            }
        });
    }

    private void setBusy(boolean value) {
        busy = value;
        btnSubmit.setEnabled(!value);
        btnSubmit.setText(value ? getString(R.string.login_wait)
                : getString(registerMode ? R.string.login_submit_register : R.string.login_submit));
    }

    private void showError(String message) {
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
    }

    private void openHome() {
        startActivity(new Intent(this, HomeActivity.class));
        finish();
    }

    @Override
    protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }
}
