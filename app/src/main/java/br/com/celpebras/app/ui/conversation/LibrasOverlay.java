package br.com.celpebras.app.ui.conversation;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.WebViewAssetLoader;
import br.com.celpebras.app.R;
import com.google.android.material.button.MaterialButton;
import org.json.JSONObject;

final class LibrasOverlay {
    private static final String PREFS = "libras";
    private static final String KEY_ENABLED = "enabled";
    private static final long SETTLE_MS = 1200;

    private final Activity activity;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final FrameLayout panel;
    private final TextView status;
    private final MaterialButton toggle;
    private WebView web;
    private boolean enabled;
    private boolean pageReady;
    private String latestText = "";
    private String signedText = "";

    private final Runnable flush = this::flushNow;

    LibrasOverlay(Activity activity) {
        this.activity = activity;
        this.prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        float d = activity.getResources().getDisplayMetrics().density;

        FrameLayout host = new FrameLayout(activity);
        host.setClipChildren(false);

        panel = new FrameLayout(activity);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(16 * d);
        bg.setStroke((int) (1 * d), ContextCompat.getColor(activity, R.color.primary));
        panel.setBackground(bg);
        panel.setElevation(8 * d);
        panel.setClipToOutline(true);
        panel.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 16 * d);
            }
        });
        panel.setVisibility(View.GONE);
        status = new TextView(activity);
        status.setText(R.string.libras_loading);
        status.setGravity(Gravity.CENTER);
        status.setTextSize(13);
        status.setPadding((int) (12 * d), 0, (int) (12 * d), 0);
        status.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        panel.addView(status, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams((int) (170 * d), (int) (230 * d));
        panelLp.gravity = Gravity.TOP | Gravity.END;
        panelLp.topMargin = (int) (44 * d);
        host.addView(panel, panelLp);

        toggle = new MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        toggle.setText(R.string.libras_toggle);
        toggle.setAllCaps(false);
        toggle.setCheckable(false);
        toggle.setMinHeight(0);
        toggle.setMinimumHeight(0);
        toggle.setInsetTop(0);
        toggle.setInsetBottom(0);
        toggle.setPadding((int) (12 * d), (int) (6 * d), (int) (12 * d), (int) (6 * d));
        toggle.setElevation(10 * d);
        FrameLayout.LayoutParams btnLp = new FrameLayout.LayoutParams(-2, (int) (36 * d));
        btnLp.gravity = Gravity.TOP | Gravity.END;
        host.addView(toggle, btnLp);
        toggle.setOnClickListener(v -> setEnabled(!enabled, true));

        FrameLayout.LayoutParams hostLp = new FrameLayout.LayoutParams(-2, -2);
        hostLp.gravity = Gravity.TOP | Gravity.END;
        hostLp.setMarginEnd((int) (12 * d));
        ((ViewGroup) activity.findViewById(android.R.id.content)).addView(host, hostLp);

        ViewCompat.setOnApplyWindowInsetsListener(host, (v, insets) -> {
            int top = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top;
            ((ViewGroup.MarginLayoutParams) v.getLayoutParams()).topMargin = top + (int) (10 * d);
            v.requestLayout();
            return insets;
        });

        enabled = prefs.getBoolean(KEY_ENABLED, false);
        applyState();
    }

    private void setEnabled(boolean value, boolean persist) {
        enabled = value;
        if (persist) prefs.edit().putBoolean(KEY_ENABLED, value).apply();
        applyState();
        if (enabled) {
            signedText = "";
            handler.removeCallbacks(flush);
            handler.postDelayed(flush, 300);
        } else {
            handler.removeCallbacks(flush);
            run("window.librasStop&&window.librasStop()");
        }
    }

    private void applyState() {
        toggle.setContentDescription(activity.getString(enabled ? R.string.libras_toggle_on_desc : R.string.libras_toggle_off_desc));
        int primary = ContextCompat.getColor(activity, R.color.primary);
        toggle.setBackgroundTintList(android.content.res.ColorStateList.valueOf(enabled ? primary : Color.WHITE));
        toggle.setTextColor(enabled ? Color.WHITE : primary);
        toggle.setStrokeColor(android.content.res.ColorStateList.valueOf(primary));
        panel.setVisibility(enabled ? View.VISIBLE : View.GONE);
        if (enabled) ensureWebView();
        if (web != null) {
            if (enabled) web.onResume(); else web.onPause();
        }
    }

    void onAgentText(String text) {
        latestText = text == null ? "" : text.trim();
        if (!enabled) return;
        handler.removeCallbacks(flush);
        handler.postDelayed(flush, SETTLE_MS);
    }

    private void flushNow() {
        if (!enabled || !pageReady || latestText.isEmpty() || latestText.equals(signedText)) return;
        String delta = latestText.startsWith(signedText) ? latestText.substring(signedText.length()) : latestText;
        signedText = latestText;
        delta = delta.trim();
        if (!delta.isEmpty()) run("window.librasSay&&window.librasSay(" + JSONObject.quote(delta) + ")");
    }

    private void run(String js) {
        if (web != null) web.evaluateJavascript(js, null);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void ensureWebView() {
        if (web != null) return;
        try {
            WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                    .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(activity))
                    .build();
            web = new WebView(activity);
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            web.setBackgroundColor(Color.WHITE);
            web.addJavascriptInterface(new Bridge(), "Android");
            web.setWebViewClient(new WebViewClient() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                    return loader.shouldInterceptRequest(r.getUrl());
                }
            });
            panel.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
            web.loadUrl("https://appassets.androidplatform.net/assets/libras/libras.html");
        } catch (RuntimeException e) {
            status.setText(R.string.libras_unavailable);
            web = null;
        }
    }

    private final class Bridge {
        @JavascriptInterface
        public void onState(String state) {
            if ("ready".equals(state)) handler.post(() -> {
                pageReady = true;
                status.setVisibility(View.GONE);
                signedText = "";
                flushNow();
            });
        }
    }

    void onPause() { if (web != null) web.onPause(); }

    void onResume() { if (web != null && enabled) web.onResume(); }

    void destroy() {
        handler.removeCallbacksAndMessages(null);
        if (web != null) {
            panel.removeView(web);
            web.destroy();
            web = null;
        }
    }
}
