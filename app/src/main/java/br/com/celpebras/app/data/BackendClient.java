package br.com.celpebras.app.data;

import br.com.celpebras.app.config.AppConfig;
import br.com.celpebras.app.data.model.SessionConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class BackendClient {

    public static final class BackendException extends IOException {
        public BackendException(String message) {
            super(message);
        }
    }

    private final OkHttpClient shortClient = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .build();

    private final OkHttpClient longClient = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.MINUTES)
            .readTimeout(10, TimeUnit.MINUTES)
            .build();

    public SessionConfig fetchSession() throws IOException {
        Request.Builder builder = new Request.Builder().url(AppConfig.apiBaseUrl() + "/session").get();
        addKey(builder);
        String body = execute(shortClient, builder.build());
        try {
            return SessionConfig.fromJson(JsonParser.parseString(body).getAsJsonObject());
        } catch (RuntimeException e) {
            throw new BackendException("Resposta inesperada do servidor ao abrir a sessão.");
        }
    }

    public String evaluate(File wav, String transcript, int durationSeconds) throws IOException {
        RequestBody form = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("transcript", transcript)
                .addFormDataPart("duration_seconds", String.valueOf(durationSeconds))
                .addFormDataPart("audio", "sessao.wav", RequestBody.create(MediaType.parse("audio/wav"), wav))
                .build();
        Request.Builder builder = new Request.Builder().url(AppConfig.apiBaseUrl() + "/avaliacao").post(form);
        addKey(builder);
        return execute(longClient, builder.build());
    }

    private void addKey(Request.Builder builder) {
        if (!AppConfig.appKey().isEmpty()) builder.header("X-App-Key", AppConfig.appKey());
    }

    private String execute(OkHttpClient client, Request request) throws IOException {
        try (Response response = client.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            String text = responseBody != null ? responseBody.string() : "";
            if (response.isSuccessful()) return text;
            throw new BackendException(describeError(response.code(), text));
        } catch (BackendException e) {
            throw e;
        } catch (UnknownHostException | ConnectException e) {
            throw new BackendException("Não consegui falar com o servidor (" + AppConfig.apiBaseUrl()
                    + "). Confirme que o backend está rodando e que o celular está na mesma rede.");
        } catch (SocketTimeoutException e) {
            throw new BackendException("O servidor demorou demais para responder. Tente novamente.");
        }
    }

    static String describeError(int httpCode, String body) {
        try {
            JsonObject error = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("error");
            StringBuilder out = new StringBuilder(error.get("message").getAsString());
            if (error.has("upstream_status")) {
                out.append(" (Gemini: HTTP ").append(error.get("upstream_status").getAsInt()).append(')');
            }
            return out.toString();
        } catch (RuntimeException ignored) {
            return "O servidor respondeu com erro HTTP " + httpCode + ".";
        }
    }
}
