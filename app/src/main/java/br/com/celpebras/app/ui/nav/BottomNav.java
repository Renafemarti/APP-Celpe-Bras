package br.com.celpebras.app.ui.nav;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import br.com.celpebras.app.R;
import br.com.celpebras.app.ui.conversation.ConversationActivity;
import br.com.celpebras.app.ui.feedback.FeedbackActivity;
import br.com.celpebras.app.ui.home.HomeActivity;
import java.util.function.Consumer;

/** Barra de navegação inferior: Início · Oral · Feedback. */
public final class BottomNav {
    public enum Tab { HOME, ORAL, FEEDBACK }

    private BottomNav() {}

    /** Configura a barra com a navegação padrão (toque na aba atual não faz nada). */
    public static void setup(Activity activity, Tab selected) {
        setup(activity, selected, tab -> {
            if (tab != selected) go(activity, tab);
        });
    }

    /** Configura a barra e entrega os toques a {@code onTab} (útil para confirmar antes de sair). */
    public static void setup(Activity activity, Tab selected, Consumer<Tab> onTab) {
        bind(activity, R.id.navHome, Tab.HOME, selected, onTab);
        bind(activity, R.id.navOral, Tab.ORAL, selected, onTab);
        bind(activity, R.id.navFeedback, Tab.FEEDBACK, selected, onTab);
    }

    @SuppressWarnings("deprecation")
    public static void go(Activity from, Tab tab) {
        Class<?> target;
        switch (tab) {
            case ORAL:
                target = ConversationActivity.class;
                break;
            case FEEDBACK:
                target = FeedbackActivity.class;
                break;
            case HOME:
            default:
                target = HomeActivity.class;
                break;
        }
        // CLEAR_TOP + SINGLE_TOP: se a tela já está na pilha, volta para ela em vez de empilhar outra
        from.startActivity(new Intent(from, target)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        from.overridePendingTransition(0, 0);
    }

    private static void bind(Activity activity, int viewId, Tab tab, Tab selected, Consumer<Tab> onTab) {
        View item = activity.findViewById(viewId);
        if (item == null) return; // layout sem barra (ex.: modo paisagem)
        item.setSelected(tab == selected);
        item.setOnClickListener(v -> onTab.accept(tab));
    }
}
