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
import br.com.celpebras.app.ui.SystemBars;
import br.com.celpebras.app.ui.home.HomeActivity;

/** Tela de entrada do app. Quem já entrou segue direto para a tela inicial. */
public final class LoginActivity extends AppCompatActivity {
    private EditText etEmail;
    private EditText etPassword;
    private TextView tvError;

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

        findViewById(R.id.btnLogin).setOnClickListener(v -> submit());
        etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit();
                return true;
            }
            return false;
        });
        // não há telas de recuperação de senha nem de cadastro no design ainda
        findViewById(R.id.btnForgot).setOnClickListener(v -> comingSoon());
        findViewById(R.id.btnSignUp).setOnClickListener(v -> comingSoon());
    }

    private void submit() {
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString();

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError(R.string.login_error_email);
            etEmail.requestFocus();
            return;
        }
        if (password.isEmpty()) {
            showError(R.string.login_error_password);
            etPassword.requestFocus();
            return;
        }
        tvError.setVisibility(View.GONE);
        AuthStore.get(this).signIn(email);
        openHome();
    }

    private void showError(int messageRes) {
        tvError.setText(messageRes);
        tvError.setVisibility(View.VISIBLE);
    }

    private void comingSoon() {
        Toast.makeText(this, R.string.coming_soon, Toast.LENGTH_SHORT).show();
    }

    private void openHome() {
        startActivity(new Intent(this, HomeActivity.class));
        finish();
    }
}
