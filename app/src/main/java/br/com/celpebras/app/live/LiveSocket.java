package br.com.celpebras.app.live;

import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

public final class LiveSocket {

    public interface Listener {
        void onSetupComplete(boolean resumed);

        void onEvent(LiveEvent event);

        void onReconnecting();

        void onFailed(String message);
    }

    /** Entrega uma URL nova (com token temporário novo) para cada reconexão. */
    public interface UrlProvider {
        String freshUrl() throws IOException;
    }

    private static final int MAX_RESUME_TRIES = 1;   // tentativas de retomar a sessão com o handle
    private static final int MAX_FRESH_TRIES = 3;    // depois disso, abre uma sessão nova do Gemini
    private static final long SETUP_TIMEOUT_MS = 10_000;
    private static final long MAX_QUEUED_BYTES = 256 * 1024;

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .pingInterval(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .connectTimeout(15, TimeUnit.SECONDS)
            .build();

    private volatile String url;
    private final UrlProvider urlProvider;
    private final JsonObject setup;
    private final String appKey;
    private final Listener listener;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "celpe-live-timer");
        t.setDaemon(true);
        return t;
    });

    private final Object lock = new Object();
    private volatile WebSocket socket;
    private volatile boolean ready;
    private volatile boolean closedByUser;
    private volatile String resumeHandle;
    private boolean everReady;
    private boolean resuming;
    private int generation;
    private int resumeTries;
    private int freshTries;
    private ScheduledFuture<?> setupTimeout;

    public LiveSocket(String url, JsonObject setup, String appKey, Listener listener) {
        this(url, null, setup, appKey, listener);
    }

    /**
     * @param urlProvider usado nas reconexões: o Gemini derruba a conexão a cada ~10 min e o token temporário
     *                    da primeira conexão não é confiável para reconectar; cada reconexão pede um novo.
     */
    public LiveSocket(String url, UrlProvider urlProvider, JsonObject setup, String appKey, Listener listener) {
        this.url = url;
        this.urlProvider = urlProvider;
        this.setup = setup;
        this.appKey = appKey;
        this.listener = listener;
    }

    public void connect() {
        open();
    }

    public boolean isReady() {
        return ready;
    }

    private void open() {
        final int gen;
        synchronized (lock) {
            if (closedByUser) return;
            gen = ++generation;
            ready = false;
            cancelSetupTimeout();
            setupTimeout = timer.schedule(() -> {
                synchronized (lock) {
                    if (gen != generation || ready || closedByUser) return;
                }
                drop(gen, -1, "O Gemini não respondeu à configuração da conversa (tempo esgotado).", true);
            }, SETUP_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        }
        final boolean reconnecting;
        synchronized (lock) {
            reconnecting = everReady;
        }
        if (reconnecting && urlProvider != null) {
            // reconexão: pede um token novo (roda na thread do timer, pode demorar alguns segundos)
            try {
                String fresh = urlProvider.freshUrl();
                if (fresh != null && !fresh.isEmpty()) url = fresh;
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("LiveSocket", "Não foi possível renovar o token; tentando com o anterior.", e);
            }
            synchronized (lock) {
                if (gen != generation || closedByUser) return;
            }
        }
        Request.Builder request = new Request.Builder().url(url);
        if (appKey != null && !appKey.isEmpty()) request.header("X-App-Key", appKey);
        socket = HTTP.newWebSocket(request.build(), new WebSocketListener() {
            @Override
            public void onOpen(@NotNull WebSocket ws, @NotNull Response response) {
                String handle = resumeHandle;
                synchronized (lock) {
                    resuming = everReady && handle != null;
                }
                ws.send(LiveProtocol.setupMessage(setup, resuming ? handle : null));
            }

            @Override
            public void onMessage(@NotNull WebSocket ws, @NotNull String text) {
                handleMessage(gen, text);
            }

            @Override
            public void onMessage(@NotNull WebSocket ws, @NotNull ByteString bytes) {
                // o Gemini entrega JSON também em frames binários
                handleMessage(gen, bytes.utf8());
            }

            @Override
            public void onClosing(@NotNull WebSocket ws, int code, @NotNull String reason) {
                ws.close(1000, null);
                drop(gen, code, reason, false);
            }

            @Override
            public void onClosed(@NotNull WebSocket ws, int code, @NotNull String reason) {
                drop(gen, code, reason, false);
            }

            @Override
            public void onFailure(@NotNull WebSocket ws, @NotNull Throwable t, Response response) {
                drop(gen, -1, describeFailure(t, response), true);
            }
        });
    }

    private void handleMessage(int gen, String json) {
        synchronized (lock) {
            if (gen != generation || closedByUser) return;
        }
        List<LiveEvent> events;
        try {
            events = LiveProtocol.parse(json);
        } catch (RuntimeException malformed) {
            return;
        }
        for (LiveEvent event : events) {
            switch (event.type) {
                case SETUP_COMPLETE: {
                    boolean wasResumed;
                    synchronized (lock) {
                        ready = true;
                        everReady = true;
                        resumeTries = 0;
                        freshTries = 0;
                        wasResumed = resuming;
                        cancelSetupTimeout();
                    }
                    listener.onSetupComplete(wasResumed);
                    break;
                }
                case RESUMPTION_HANDLE:
                    resumeHandle = event.text;
                    break;
                case ERROR:
                    listener.onFailed("O Gemini retornou um erro: " + event.text);
                    break;
                default:
                    listener.onEvent(event);
            }
        }
    }

    private void drop(int gen, int code, String reason, boolean failure) {
        long delay;
        synchronized (lock) {
            if (gen != generation || closedByUser) return;
            ready = false;
            cancelSetupTimeout();
            boolean canResume = everReady && resumeHandle != null && resumeTries < MAX_RESUME_TRIES;
            if (canResume) {
                resumeTries++;
                delay = 400L;
            } else if (everReady && freshTries < MAX_FRESH_TRIES) {
                // a retomada não funcionou: abre uma sessão NOVA (o aplicativo reenvia o contexto da conversa)
                resumeHandle = null;
                freshTries++;
                delay = 500L * freshTries;
                android.util.Log.w("LiveSocket", "Retomada falhou (" + reason + "); abrindo sessão nova.");
            } else {
                generation++;
                closedByUser = true;
                WebSocket ws = socket;
                if (ws != null) ws.cancel();
                timer.shutdownNow();
                String message = failure ? reason : describeClose(code, reason);
                listener.onFailed(message);
                return;
            }
        }
        listener.onReconnecting();
        try {
            timer.schedule(this::open, delay, TimeUnit.MILLISECONDS);
        } catch (RuntimeException rejected) {
            android.util.Log.w("LiveSocket", "Falha ao agendar reconexão.", rejected);
        }
    }

    public void sendAudio(byte[] pcm, int length) {
        WebSocket ws = socket;
        if (!ready || ws == null) return;
        if (ws.queueSize() > MAX_QUEUED_BYTES) return;
        ws.send(LiveProtocol.audioMessage(pcm, length));
    }

    public void sendText(String text) {
        WebSocket ws = socket;
        if (ready && ws != null) ws.send(LiveProtocol.textMessage(text));
    }

    public void sendToolResponse(String id, String name, JsonObject response) {
        WebSocket ws = socket;
        if (ready && ws != null) ws.send(LiveProtocol.toolResponseMessage(id, name, response));
    }

    public void endAudioStream() {
        WebSocket ws = socket;
        if (ready && ws != null) ws.send(LiveProtocol.audioStreamEndMessage());
    }

    public void close() {
        WebSocket ws;
        synchronized (lock) {
            closedByUser = true;
            ready = false;
            generation++;
            cancelSetupTimeout();
            ws = socket;
        }
        if (ws != null) ws.close(1000, "fim da conversa");
        timer.shutdownNow();
    }

    private void cancelSetupTimeout() {
        if (setupTimeout != null) {
            setupTimeout.cancel(false);
            setupTimeout = null;
        }
    }

    private static String describeFailure(Throwable t, Response response) {
        if (response != null) {
            String body = "";
            try {
                ResponseBody b = response.body();
                if (b != null) body = b.string();
            } catch (IOException ignored) {
            }
            if (body.length() > 240) body = body.substring(0, 240) + "…";
            return "Não foi possível conectar à conversa (HTTP " + response.code() + ")"
                    + (body.isEmpty() ? "." : ": " + body);
        }
        String detail = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
        return "Não foi possível conectar à conversa: " + detail;
    }

    private static String describeClose(int code, String reason) {
        String detail = reason == null || reason.isEmpty() ? "sem motivo informado" : reason;
        return "A conexão da conversa foi encerrada (código " + code + "): " + detail;
    }
}
