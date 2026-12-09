package br.com.celpebras.app.data;

import br.com.celpebras.app.config.AppConfig;
import br.com.celpebras.app.data.model.SessionConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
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

    public static class BackendException extends IOException {
        public BackendException(String message) {
            super(message);
        }
    }

    public static final class SessionExpiredException extends BackendException {
        public SessionExpiredException(String message) {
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

    public JsonArray fetchPractices(String token) throws IOException {
        Request.Builder builder = new Request.Builder().url(AppConfig.apiBaseUrl() + "/praticas?limit=" + PracticeHistory.MAX_ENTRIES).get();
        addKey(builder);
        addToken(builder, token);
        String body = execute(shortClient, builder.build());
        try {
            JsonArray items = JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("items");
            JsonArray result = new JsonArray();
            for (JsonElement element : items) {
                JsonObject item = element.getAsJsonObject();
                JsonObject entry = new JsonObject();
                entry.addProperty("t", item.get("created_at").getAsLong());
                entry.add("report", item.get("report"));
                result.add(entry);
            }
            return result;
        } catch (RuntimeException e) {
            throw new BackendException("Resposta inesperada do servidor ao buscar o histórico.");
        }
    }

    public String evaluate(File wav, String transcript, int durationSeconds, String token) throws IOException {
        return evaluate(wav, null, transcript, durationSeconds, token);
    }


    public String evaluate(File wav, File conversation, String transcript, int durationSeconds, String token)
            throws IOException {
        MultipartBody.Builder multipart = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("transcript", transcript)
                .addFormDataPart("duration_seconds", String.valueOf(durationSeconds))
                .addFormDataPart("audio", "sessao.wav", RequestBody.create(MediaType.parse("audio/wav"), wav));
        if (conversation != null && token != null) {
            multipart.addFormDataPart("conversation", "conversa.m4a",
                    RequestBody.create(MediaType.parse("audio/mp4"), conversation));
        }
        RequestBody form = multipart.build();
        Request.Builder builder = new Request.Builder().url(AppConfig.apiBaseUrl() + "/avaliacao").post(form);
        addKey(builder);
        if (token != null) addToken(builder, token);
        return execute(longClient, builder.build());
    }

    public void downloadConversation(String token, String audioId, File target) throws IOException {
        Request.Builder builder = new Request.Builder().url(AppConfig.apiBaseUrl() + "/conversas/" + audioId).get();
        addKey(builder);
        addToken(builder, token);
        File part = new File(target.getPath() + ".part");
        try (Response response = longClient.newCall(builder.build()).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null) {
                String text = body != null ? body.string() : "";
                String message = describeError(response.code(), text);
                if (response.code() == 401) throw new SessionExpiredException(message);
                throw new BackendException(message);
            }
            try (InputStream in = body.byteStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
            if (!part.renameTo(target)) throw new BackendException("Não foi possível salvar a conversa no aparelho.");
        } catch (BackendException e) {
            throw e;
        } catch (UnknownHostException | ConnectException e) {
            throw new BackendException("Não consegui falar com o servidor. Verifique sua conexão.");
        } catch (SocketTimeoutException e) {
            throw new BackendException("O servidor demorou demais para responder. Tente novamente.");
        } finally {
            if (part.exists() && !part.delete()) part.deleteOnExit();
        }
    }

    private void addKey(Request.Builder builder) {
        if (!AppConfig.appKey().isEmpty()) builder.header("X-App-Key", AppConfig.appKey());
    }

    private void addToken(Request.Builder builder, String token) {
        builder.header("Authorization", "Bearer " + token);
    }

    private String execute(OkHttpClient client, Request request) throws IOException {
        try (Response response = client.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            String text = responseBody != null ? responseBody.string() : "";
            if (response.isSuccessful()) return text;
            String message = describeError(response.code(), text);
            if (response.code() == 401 && request.header("Authorization") != null) {
                throw new SessionExpiredException(message);
            }
            throw new BackendException(message);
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
