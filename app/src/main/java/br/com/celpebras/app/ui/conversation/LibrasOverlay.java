package br.com.celpebras.app.ui.conversation;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import androidx.webkit.WebViewAssetLoader;
import br.com.celpebras.app.BuildConfig;
import br.com.celpebras.app.R;
import com.google.android.material.button.MaterialButton;
import org.json.JSONObject;

final class LibrasOverlay {
    private static final String TAG = "Libras";
    private static final String PREFS = "libras";
    private static final String KEY_ENABLED = "enabled";
    private static final long SETTLE_MS = 400;
    private static final long LOAD_TIMEOUT_MS = 90_000;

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
    private final Runnable loadTimeout;

    LibrasOverlay(Activity activity) {
        this.activity = activity;
        this.loadTimeout = () -> {
            if (!pageReady) showStatus(this.activity.getString(R.string.libras_unavailable));
        };
        this.prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.panel = activity.findViewById(R.id.librasPanel);
        this.status = activity.findViewById(R.id.tvLibrasStatus);
        this.toggle = activity.findViewById(R.id.btnLibras);
        if (panel == null || status == null || toggle == null) return;

        toggle.setOnClickListener(v -> setEnabled(!enabled, true));
        enabled = prefs.getBoolean(KEY_ENABLED, false);
        applyState();
    }

    private boolean available() {
        return panel != null && status != null && toggle != null;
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
        toggle.setBackgroundTintList(ColorStateList.valueOf(enabled ? primary : Color.WHITE));
        toggle.setTextColor(enabled ? Color.WHITE : primary);
        toggle.setStrokeColor(ColorStateList.valueOf(primary));
        panel.setVisibility(enabled ? View.VISIBLE : View.GONE);
        if (enabled) ensureWebView();
        if (web != null) {
            if (enabled) web.onResume(); else web.onPause();
        }
    }

    void onAgentText(String text) {
        latestText = text == null ? "" : text.trim();
        if (!available() || !enabled) return;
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

    private void showStatus(String text) {
        status.setText(text);
        status.setVisibility(View.VISIBLE);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void ensureWebView() {
        if (web != null) return;
        try {
            WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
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
            web.setWebChromeClient(new WebChromeClient() {
                @Override
                public boolean onConsoleMessage(ConsoleMessage m) {
                    Log.d(TAG, m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                    return true;
                }

                @Override
                public boolean onJsAlert(WebView v, String url, String message, JsResult result) {
                    Log.w(TAG, "alert: " + message);
                    result.confirm();
                    handler.post(() -> showStatus(message));
                    return true;
                }
            });
            web.setWebViewClient(new WebViewClient() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                    return loader.shouldInterceptRequest(r.getUrl());
                }

                @Override
                public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                    handler.post(() -> {
                        discardWebView();
                        showStatus(activity.getString(R.string.libras_unavailable));
                    });
                    return true;
                }
            });
            showStatus(activity.getString(R.string.libras_loading));
            panel.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
            web.loadUrl("https://appassets.androidplatform.net/assets/libras/libras.html");
            handler.removeCallbacks(loadTimeout);
            handler.postDelayed(loadTimeout, LOAD_TIMEOUT_MS);
        } catch (RuntimeException e) {
            showStatus(activity.getString(R.string.libras_unavailable));
            web = null;
        }
    }

    private void discardWebView() {
        pageReady = false;
        if (web != null) {
            panel.removeView(web);
            web.destroy();
            web = null;
        }
    }

    private final class Bridge {
        @JavascriptInterface
        public void onState(String state) {
            if (state == null) return;
            if ("ready".equals(state)) {
                handler.post(() -> {
                    handler.removeCallbacks(loadTimeout);
                    pageReady = true;
                    status.setVisibility(View.GONE);
                    signedText = "";
                    flushNow();
                });
            } else if (state.startsWith("progress:")) {
                try {
                    int pct = Integer.parseInt(state.substring(9));
                    handler.post(() -> {
                        if (!pageReady) showStatus(activity.getString(R.string.libras_progress, pct));
                    });
                } catch (NumberFormatException ignored) {
                }
            } else if (state.startsWith("error:")) {
                Log.e(TAG, state);
                handler.post(() -> {
                    if (!pageReady) showStatus(activity.getString(R.string.libras_unavailable));
                });
            } else {
                Log.w(TAG, state);
            }
        }
    }

    void onPause() { if (web != null) web.onPause(); }

    void onResume() { if (web != null && enabled) web.onResume(); }

    void destroy() {
        handler.removeCallbacksAndMessages(null);
        discardWebView();
    }
}