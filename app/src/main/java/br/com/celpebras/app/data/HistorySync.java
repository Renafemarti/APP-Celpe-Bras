package br.com.celpebras.app.data;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import br.com.celpebras.app.ui.login.AuthGuard;
import com.google.gson.JsonArray;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class HistorySync {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private HistorySync() {}

    public static void refresh(Activity activity, Runnable onChanged) {
        AuthStore auth = AuthStore.get(activity);
        if (!auth.isSignedIn()) return;
        EXECUTOR.execute(() -> {
            try {
                String token = auth.freshAccessToken();
                if (token == null) return;
                JsonArray items = new BackendClient().fetchPractices(token);
                MAIN.post(() -> {
                    if (isGone(activity) || !auth.isSignedIn()) return;
                    PracticeHistory.get(activity).replaceAll(items);
                    onChanged.run();
                });
            } catch (BackendClient.SessionExpiredException e) {

                MAIN.post(() -> {
                    if (isGone(activity)) return;
                    auth.signOut();
                    AuthGuard.toLogin(activity);
                });
            } catch (IOException | RuntimeException ignored) {
            }
        });
    }

    private static boolean isGone(Activity activity) {
        return activity.isFinishing() || activity.isDestroyed();
    }
}
