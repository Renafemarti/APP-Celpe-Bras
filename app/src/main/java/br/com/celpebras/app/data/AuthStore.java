package br.com.celpebras.app.data;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;

public final class AuthStore {
    private static final String PREFS = "auth";
    private static final String KEY_EMAIL = "email";
    private static final String KEY_NAME = "name";
    private static final String KEY_ACCESS = "access_token";
    private static final String KEY_REFRESH = "refresh_token";
    private static final String KEY_EXPIRES = "expires_at";
    private static final long MARGIN_SECONDS = 60;
    private static final Object LOCK = new Object();

    private final Context appContext;
    private final SharedPreferences prefs;

    private AuthStore(Context context) {
        appContext = context.getApplicationContext();
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static AuthStore get(Context context) {
        return new AuthStore(context);
    }

    public boolean isSignedIn() {
        return prefs.getString(KEY_REFRESH, null) != null;
    }

    public String email() {
        return prefs.getString(KEY_EMAIL, null);
    }

    public String name() {
        return prefs.getString(KEY_NAME, null);
    }

    public String rawAccessToken() {
        return prefs.getString(KEY_ACCESS, null);
    }

    public void signIn(SupabaseAuth.Session session) {
        PracticeHistory.get(appContext).clear();
        save(session);
    }

    public void signOut() {
        prefs.edit().remove(KEY_EMAIL).remove(KEY_NAME).remove(KEY_ACCESS).remove(KEY_REFRESH).remove(KEY_EXPIRES).apply();
        PracticeHistory.get(appContext).clear();
    }


    public String freshAccessToken() throws IOException {
        synchronized (LOCK) {
            String refresh = prefs.getString(KEY_REFRESH, null);
            if (refresh == null) return null;
            String access = prefs.getString(KEY_ACCESS, null);
            long expiresAt = prefs.getLong(KEY_EXPIRES, 0);
            if (access != null && expiresAt - System.currentTimeMillis() / 1000 > MARGIN_SECONDS) return access;
            try {
                SupabaseAuth.Session renewed = new SupabaseAuth().refresh(refresh);
                save(new SupabaseAuth.Session(renewed.accessToken, renewed.refreshToken,
                        renewed.expiresAtSeconds, email(), renewed.name != null ? renewed.name : name()));
                return renewed.accessToken;
            } catch (BackendClient.SessionExpiredException e) {
                signOut();
                throw e;
            }
        }
    }

    private void save(SupabaseAuth.Session session) {
        prefs.edit()
                .putString(KEY_EMAIL, session.email)
                .putString(KEY_NAME, session.name)
                .putString(KEY_ACCESS, session.accessToken)
                .putString(KEY_REFRESH, session.refreshToken)
                .putLong(KEY_EXPIRES, session.expiresAtSeconds)
                .apply();
    }
}
