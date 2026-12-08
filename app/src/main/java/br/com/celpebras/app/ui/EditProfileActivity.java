package br.com.celpebras.app.ui;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Patterns;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import br.com.celpebras.app.R;

import com.google.android.material.textfield.TextInputEditText;

public final class EditProfileActivity extends AppCompatActivity {

    private TextInputEditText etEditName;
    private TextInputEditText etEditEmail;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_edit_profile);

        etEditName = findViewById(R.id.etEditName);
        etEditEmail = findViewById(R.id.etEditEmail);

        carregarDados();

        findViewById(R.id.btnSaveProfile).setOnClickListener(v -> salvarAlteracoes());

        findViewById(R.id.btnCancelEditProfile).setOnClickListener(v -> finish());
    }

    private void carregarDados() {

        SharedPreferences preferences = getSharedPreferences(
                "celpebras_usuario",
                MODE_PRIVATE
        );

        etEditName.setText(preferences.getString("nome", ""));
        etEditEmail.setText(preferences.getString("email", ""));
    }

    private void salvarAlteracoes() {

        String nome = obterTexto(etEditName);
        String email = obterTexto(etEditEmail);

        if (nome.isEmpty()) {
            etEditName.setError("Informe seu nome.");
            etEditName.requestFocus();
            return;
        }

        if (email.isEmpty()) {
            etEditEmail.setError("Informe seu e-mail.");
            etEditEmail.requestFocus();
            return;
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEditEmail.setError("Informe um e-mail válido.");
            etEditEmail.requestFocus();
            return;
        }

        SharedPreferences preferences = getSharedPreferences(
                "celpebras_usuario",
                MODE_PRIVATE
        );

        preferences.edit()
                .putString("nome", nome)
                .putString("email", email)
                .apply();

        Toast.makeText(
                this,
                "Perfil atualizado com sucesso!",
                Toast.LENGTH_SHORT
        ).show();

        setResult(RESULT_OK);
        finish();
    }

    private String obterTexto(TextInputEditText campo) {
        return campo.getText() != null
                ? campo.getText().toString().trim()
                : "";
    }
}
