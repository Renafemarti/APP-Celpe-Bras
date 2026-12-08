package br.com.celpebras.app.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Guarda no aparelho se há alguém "logado".
 *
 * ATENÇÃO: o backend ainda não tem autenticação. Por isso o login só confere o formato do
 * e-mail e lembra a sessão localmente; nenhuma senha é validada nem armazenada. Quando o
 * backend tiver login, chame-o em {@code LoginActivity} antes de {@link #signIn(String)}.
 */
public final class AuthStore {
    private static final String PREFS = "auth";
    private static final String KEY_EMAIL = "email";

    private final SharedPreferences prefs;

    private AuthStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static AuthStore get(Context context) {
        return new AuthStore(context);
    }

    public boolean isSignedIn() {
        return prefs.getString(KEY_EMAIL, null) != null;
    }

    public String email() {
        return prefs.getString(KEY_EMAIL, null);
    }

    public void signIn(String email) {
        prefs.edit().putString(KEY_EMAIL, email).apply();
    }

    public void signOut() {
        prefs.edit().remove(KEY_EMAIL).apply();
    }
}
