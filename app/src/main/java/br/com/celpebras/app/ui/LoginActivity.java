package br.com.celpebras.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;
import android.content.SharedPreferences;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

public final class LoginActivity extends AppCompatActivity {

    private TextInputEditText etEmail;
    private TextInputEditText etPassword;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_login);

        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);

        MaterialButton btnLogin = findViewById(R.id.btnLogin);

        MaterialButton btnContinue = findViewById(
                R.id.btnContinueWithoutAccount
        );

        btnLogin.setOnClickListener(v -> realizarLogin());

        findViewById(R.id.tvCreateAccount).setOnClickListener(v -> {
            startActivity(
                    new Intent(this, CadastroActivity.class)
            );
        });

        findViewById(R.id.tvForgotPassword).setOnClickListener(v -> {
            recuperarSenha();
        });

        btnContinue.setOnClickListener(v -> abrirInicio());
    }

    private void realizarLogin() {

        String email = etEmail.getText() != null
                ? etEmail.getText().toString().trim()
                : "";

        String senha = etPassword.getText() != null
                ? etPassword.getText().toString()
                : "";

        if (email.isEmpty() || senha.isEmpty()) {
            Toast.makeText(
                    this,
                    "Preencha o e-mail e a senha.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.setError("Informe um e-mail válido.");
            return;
        }

        SharedPreferences preferences = getSharedPreferences(
                "celpebras_usuario",
                MODE_PRIVATE
        );

        String emailSalvo = preferences.getString("email", "");
        String tipoConta = preferences.getString("tipo_conta", "");

        if (emailSalvo.isEmpty() || !email.equalsIgnoreCase(emailSalvo)) {
            Toast.makeText(
                    this,
                    "Conta não encontrada neste dispositivo.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }

        if ("professor".equals(tipoConta)) {

            startActivity(new Intent(this, ProfessorActivity.class));

        } else {

            startActivity(new Intent(this, HomeActivity.class));

        }

        finish();
    }

    private void recuperarSenha() {

        EditText campoEmail = new EditText(this);

        campoEmail.setSingleLine(true);
        campoEmail.setHint("Digite seu e-mail");

        campoEmail.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        );

        if (etEmail.getText() != null) {
            campoEmail.setText(etEmail.getText().toString());
        }

        int padding = (int) (
                20 * getResources().getDisplayMetrics().density
        );

        campoEmail.setPadding(
                padding,
                padding,
                padding,
                padding
        );

        new AlertDialog.Builder(this)
                .setTitle("Recuperar senha")
                .setMessage(
                        "Informe o e-mail utilizado no cadastro."
                )
                .setView(campoEmail)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Continuar", (dialog, which) -> {

                    String email = campoEmail.getText()
                            .toString().trim();

                    if (email.isEmpty()) {

                        Toast.makeText(
                                this,
                                "Informe seu e-mail.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    if (!android.util.Patterns.EMAIL_ADDRESS
                            .matcher(email).matches()) {

                        Toast.makeText(
                                this,
                                "Informe um e-mail válido.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    Toast.makeText(
                            this,
                            "A recuperação será conectada ao servidor.",
                            Toast.LENGTH_LONG
                    ).show();

                })
                .show();
    }

    private void abrirInicio() {

        startActivity(
                new Intent(this, HomeActivity.class)
        );

        finish();
    }
}