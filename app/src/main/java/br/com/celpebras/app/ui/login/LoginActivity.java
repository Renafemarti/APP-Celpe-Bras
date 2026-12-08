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
    private static final int MIN_CODE = 6;

    private enum Mode { LOGIN, REGISTER, FORGOT_EMAIL, FORGOT_CODE }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final SupabaseAuth auth = new SupabaseAuth();

    private EditText etName;
    private EditText etEmail;
    private EditText etCode;
    private EditText etPassword;
    private View tvNameLabel;
    private View tvCodeLabel;
    private TextView tvPasswordLabel;
    private TextView tvError;
    private TextView tvTitle;
    private TextView tvSubtitle;
    private TextView btnForgot;
    private TextView tvSwitchPrompt;
    private TextView btnSwitch;
    private TextView btnGuest;
    private MaterialButton btnSubmit;

    private Mode mode = Mode.LOGIN;
    private boolean busy;
    private SupabaseAuth.Session recoverySession;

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

        etName = findViewById(R.id.etName);
        etEmail = findViewById(R.id.etEmail);
        etCode = findViewById(R.id.etCode);
        etPassword = findViewById(R.id.etPassword);
        tvNameLabel = findViewById(R.id.tvNameLabel);
        tvCodeLabel = findViewById(R.id.tvCodeLabel);
        tvPasswordLabel = findViewById(R.id.tvPasswordLabel);
        tvError = findViewById(R.id.tvError);
        tvTitle = findViewById(R.id.tvTitle);
        tvSubtitle = findViewById(R.id.tvSubtitle);
        btnForgot = findViewById(R.id.btnForgot);
        tvSwitchPrompt = findViewById(R.id.tvSwitchPrompt);
        btnSwitch = findViewById(R.id.btnSignUp);
        btnGuest = findViewById(R.id.btnGuest);
        btnSubmit = findViewById(R.id.btnLogin);

        btnSubmit.setOnClickListener(v -> submit());
        TextView.OnEditorActionListener onDone = (v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit();
                return true;
            }
            return false;
        };
        etPassword.setOnEditorActionListener(onDone);
        etEmail.setOnEditorActionListener(onDone);
        btnForgot.setOnClickListener(v -> {
            if (busy) return;
            if (mode == Mode.FORGOT_CODE) {
                sendCode();
            } else {
                setMode(Mode.FORGOT_EMAIL);
            }
        });
        btnGuest.setOnClickListener(v -> {
            if (busy) return;
            startActivity(ConversationActivity.guestIntent(this));
        });
        applyMode();
    }

    private void setMode(Mode newMode) {
        mode = newMode;
        recoverySession = null;
        tvError.setVisibility(View.GONE);
        etPassword.setText("");
        etCode.setText("");
        applyMode();
    }

    private void applyMode() {
        boolean register = mode == Mode.REGISTER;
        boolean forgotEmail = mode == Mode.FORGOT_EMAIL;
        boolean forgotCode = mode == Mode.FORGOT_CODE;
        boolean forgot = forgotEmail || forgotCode;

        switch (mode) {
            case REGISTER:
                tvTitle.setText(R.string.login_title_register);
                tvSubtitle.setText(R.string.login_subtitle_register);
                break;
            case FORGOT_EMAIL:
                tvTitle.setText(R.string.login_title_forgot);
                tvSubtitle.setText(R.string.login_subtitle_forgot);
                break;
            case FORGOT_CODE:
                tvTitle.setText(R.string.login_title_reset);
                tvSubtitle.setText(getString(R.string.login_subtitle_reset, etEmail.getText().toString().trim()));
                break;
            case LOGIN:
            default:
                tvTitle.setText(R.string.login_title);
                tvSubtitle.setText(R.string.login_subtitle);
                break;
        }

        tvNameLabel.setVisibility(register ? View.VISIBLE : View.GONE);
        etName.setVisibility(register ? View.VISIBLE : View.GONE);
        tvCodeLabel.setVisibility(forgotCode ? View.VISIBLE : View.GONE);
        etCode.setVisibility(forgotCode ? View.VISIBLE : View.GONE);
        etEmail.setEnabled(!forgotCode);
        tvPasswordLabel.setVisibility(forgotEmail ? View.GONE : View.VISIBLE);
        etPassword.setVisibility(forgotEmail ? View.GONE : View.VISIBLE);
        tvPasswordLabel.setText(forgotCode ? R.string.login_new_password : R.string.login_password);

        etPassword.setAutofillHints(register || forgotCode ? "newPassword" : "password");
        etEmail.setImeOptions(register || forgotEmail ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NEXT);

        btnSubmit.setText(submitLabel());

        btnForgot.setVisibility(mode == Mode.LOGIN || forgotCode ? View.VISIBLE : View.INVISIBLE);
        btnForgot.setText(forgotCode ? R.string.login_resend_code : R.string.login_forgot);

        tvSwitchPrompt.setText(forgot ? R.string.login_remembered : register ? R.string.login_have_account : R.string.login_no_account);
        btnSwitch.setText(forgot || register ? R.string.login_sign_in : R.string.login_sign_up);
        if (forgot) {
            btnSwitch.setOnClickListener(v -> {
                if (!busy) setMode(Mode.LOGIN);
            });
        } else {
            btnSwitch.setOnClickListener(v -> {
                if (!busy) setMode(mode == Mode.LOGIN ? Mode.REGISTER : Mode.LOGIN);
            });
        }
    }

    private int submitLabel() {
        switch (mode) {
            case REGISTER:
                return R.string.login_submit_register;
            case FORGOT_EMAIL:
                return R.string.login_submit_forgot;
            case FORGOT_CODE:
                return R.string.login_submit_reset;
            case LOGIN:
            default:
                return R.string.login_submit;
        }
    }

    private void submit() {
        if (busy) return;
        String email = etEmail.getText().toString().trim();
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError(getString(R.string.login_error_email));
            etEmail.requestFocus();
            return;
        }
        switch (mode) {
            case FORGOT_EMAIL:
                sendCode();
                return;
            case FORGOT_CODE:
                resetPassword(email);
                return;
            case REGISTER:
            case LOGIN:
            default:
                signInOrUp(email);
        }
    }

    private void signInOrUp(String email) {
        final boolean register = mode == Mode.REGISTER;
        String name = etName.getText().toString().trim();
        String password = etPassword.getText().toString();

        if (register && name.length() < 2) {
            showError(getString(R.string.login_error_name));
            etName.requestFocus();
            return;
        }
        if (password.isEmpty()) {
            showError(getString(R.string.login_error_password));
            etPassword.requestFocus();
            return;
        }
        if (register && password.length() < MIN_PASSWORD) {
            showError(getString(R.string.login_error_password_short, MIN_PASSWORD));
            etPassword.requestFocus();
            return;
        }
        run(() -> register ? auth.signUp(email, password, name) : auth.signIn(email, password), session -> {
            if (session == null) {
                //projeto com confirmação de e-mail: a conta existe, falta confirmar antes de entrar
                setMode(Mode.LOGIN);
                Toast.makeText(this, R.string.login_confirm_email, Toast.LENGTH_LONG).show();
                return;
            }
            AuthStore.get(this).signIn(session);
            openHome();
        });
    }

    /** Passo 1 da recuperação: o Supabase envia o código para o e-mail. */
    private void sendCode() {
        String email = etEmail.getText().toString().trim();
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError(getString(R.string.login_error_email));
            return;
        }
        run(() -> {
            auth.sendRecoveryCode(email);
            return null;
        }, ignored -> {
            boolean first = mode == Mode.FORGOT_EMAIL;
            if (first) {
                mode = Mode.FORGOT_CODE;
                applyMode();
                etCode.requestFocus();
            }
            Toast.makeText(this, R.string.login_code_sent, Toast.LENGTH_LONG).show();
        });
    }

    /** Passo 2: confere o código e troca a senha; em seguida o usuário já entra. */
    private void resetPassword(String email) {
        String code = etCode.getText().toString().trim();
        String newPassword = etPassword.getText().toString();
        if (code.length() < MIN_CODE) {
            showError(getString(R.string.login_error_code));
            etCode.requestFocus();
            return;
        }
        if (newPassword.length() < MIN_PASSWORD) {
            showError(getString(R.string.login_error_password_short, MIN_PASSWORD));
            etPassword.requestFocus();
            return;
        }
        run(() -> {
            if (recoverySession == null) recoverySession = auth.verifyRecoveryCode(email, code);
            auth.updatePassword(recoverySession.accessToken, newPassword);
            return recoverySession;
        }, session -> {
            AuthStore.get(this).signIn(session);
            Toast.makeText(this, R.string.login_password_changed, Toast.LENGTH_SHORT).show();
            openHome();
        });
    }

    private interface NetworkCall<T> {
        T run() throws IOException;
    }

    private interface Done<T> {
        void accept(T result);
    }

    private <T> void run(NetworkCall<T> call, Done<T> onSuccess) {
        tvError.setVisibility(View.GONE);
        setBusy(true);
        executor.execute(() -> {
            try {
                T result = call.run();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBusy(false);
                    onSuccess.accept(result);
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
        btnSubmit.setText(value ? getString(R.string.login_wait) : getString(submitLabel()));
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
