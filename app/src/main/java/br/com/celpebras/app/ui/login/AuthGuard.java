package br.com.celpebras.app.ui.login;

import android.app.Activity;
import android.content.Intent;
import br.com.celpebras.app.data.AuthStore;
import br.com.celpebras.app.data.SupabaseAuth;

public final class AuthGuard {
    private AuthGuard() {}
    public static boolean redirectIfSignedOut(Activity activity) {
        if (AuthStore.get(activity).isSignedIn()) return false;
        toLogin(activity);
        return true;
    }

    public static void toLogin(Activity activity) {
        activity.startActivity(new Intent(activity, LoginActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        activity.finish();
    }

    public static void signOut(Activity activity) {
        AuthStore auth = AuthStore.get(activity);
        String token = auth.rawAccessToken();
        auth.signOut();
        if (token != null) {
            new Thread(() -> {
                try {
                    new SupabaseAuth().signOut(token);
                } catch (Exception ignored) {
                    //sem rede a sessão local já foi apagada
                }
            }, "celpe-logout").start();
        }
        toLogin(activity);
    }
}
