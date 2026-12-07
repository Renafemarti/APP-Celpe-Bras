package br.com.celpebras.app.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Patterns;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

public final class CadastroActivity extends AppCompatActivity {

    private TextInputEditText etName;
    private TextInputEditText etEmail;
    private TextInputEditText etPassword;
    private TextInputEditText etConfirmPassword;

    private RadioGroup rgUserType;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_cadastro);

        etName = findViewById(R.id.etName);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        etConfirmPassword = findViewById(R.id.etConfirmPassword);

        rgUserType = findViewById(R.id.rgUserType);

        MaterialButton btnRegister = findViewById(R.id.btnRegister);

        btnRegister.setOnClickListener(v -> cadastrar());

        findViewById(R.id.tvBackToLogin).setOnClickListener(v -> {
            finish();
        });
    }

    private void cadastrar() {

        String nome = obterTexto(etName);
        String email = obterTexto(etEmail);
        String senha = obterTexto(etPassword);
        String confirmarSenha = obterTexto(etConfirmPassword);

        // Verifica os campos obrigatórios.
        if (nome.isEmpty() || email.isEmpty()
                || senha.isEmpty() || confirmarSenha.isEmpty()) {

            Toast.makeText(
                    this,
                    "Preencha todos os campos.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        // Verifica o formato do e-mail.
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {

            etEmail.setError("Informe um e-mail válido.");
            etEmail.requestFocus();

            return;
        }

        // Verifica o tamanho da senha.
        if (senha.length() < 8) {

            etPassword.setError(
                    "A senha deve ter pelo menos 8 caracteres."
            );

            etPassword.requestFocus();

            return;
        }

        // Verifica se as senhas são iguais.
        if (!senha.equals(confirmarSenha)) {

            etConfirmPassword.setError("As senhas não coincidem.");
            etConfirmPassword.requestFocus();

            return;
        }

        // Identifica o tipo de conta.
        int tipoSelecionado = rgUserType.getCheckedRadioButtonId();

        if (tipoSelecionado == -1) {

            Toast.makeText(
                    this,
                    "Selecione o tipo de conta.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        String tipoConta;

        if (tipoSelecionado == R.id.rbTeacher) {
            tipoConta = "professor";
        } else {
            tipoConta = "aluno";
        }

        // Salva os dados básicos localmente.
        SharedPreferences preferences = getSharedPreferences(
                "celpebras_usuario",
                MODE_PRIVATE
        );

        preferences.edit()
                .putString("nome", nome)
                .putString("email", email)
                .putString("tipo_conta", tipoConta)
                .apply();

        // Informa o resultado.
        Toast.makeText(
                this,
                "Cadastro demonstrativo realizado com sucesso!",
                Toast.LENGTH_LONG
        ).show();

        // Redireciona conforme o perfil.
        if ("professor".equals(tipoConta)) {

            startActivity(
                    new Intent(this, ProfessorActivity.class)
            );

        } else {

            startActivity(
                    new Intent(this, HomeActivity.class)
            );

        }

        finish();
    }

    private String obterTexto(TextInputEditText campo) {

        return campo.getText() != null
                ? campo.getText().toString().trim()
                : "";
    }
}