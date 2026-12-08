package br.com.celpebras.app.data;

import br.com.celpebras.app.config.AppConfig;
import br.com.celpebras.app.data.BackendClient.BackendException;
import br.com.celpebras.app.data.BackendClient.SessionExpiredException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;


public final class SupabaseAuth {

    public static final class Session {
        public final String accessToken;
        public final String refreshToken;
        public final long expiresAtSeconds;
        public final String email;

        Session(String accessToken, String refreshToken, long expiresAtSeconds, String email) {
            this.accessToken = accessToken;
            this.refreshToken = refreshToken;
            this.expiresAtSeconds = expiresAtSeconds;
            this.email = email;
        }
    }

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .build();

    public static boolean isConfigured() {
        return !AppConfig.supabaseUrl().isEmpty() && !AppConfig.supabaseAnonKey().isEmpty();
    }

    public Session signIn(String email, String password) throws IOException {
        JsonObject body = credentials(email, password);
        return parseSession(post("/auth/v1/token?grant_type=password", body, null, false), email);
    }

    public Session signUp(String email, String password) throws IOException {
        JsonObject body = credentials(email, password);
        JsonObject response = post("/auth/v1/signup", body, null, false);
        if (!response.has("access_token") || response.get("access_token").isJsonNull()) return null;
        return parseSession(response, email);
    }


    public Session refresh(String refreshToken) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("refresh_token", refreshToken);
        return parseSession(post("/auth/v1/token?grant_type=refresh_token", body, null, true), null);
    }

    public void signOut(String accessToken) throws IOException {
        post("/auth/v1/logout?scope=local", new JsonObject(), accessToken, false);
    }

    private static JsonObject credentials(String email, String password) {
        JsonObject body = new JsonObject();
        body.addProperty("email", email);
        body.addProperty("password", password);
        return body;
    }

    private JsonObject post(String path, JsonObject body, String bearer, boolean expiredOnRejection) throws IOException {
        if (!isConfigured()) {
            throw new BackendException("O login não está configurado neste app (veja supabase.url e supabase.anon.key no local.properties).");
        }
        Request request = new Request.Builder()
                .url(AppConfig.supabaseUrl() + path)
                .header("apikey", AppConfig.supabaseAnonKey())
                .header("Authorization", "Bearer " + (bearer != null ? bearer : AppConfig.supabaseAnonKey()))
                .post(RequestBody.create(JSON, body.toString()))
                .build();
        try (Response response = client.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            String text = responseBody != null ? responseBody.string() : "";
            if (response.isSuccessful()) {
                if (text.trim().isEmpty()) return new JsonObject();
                try {
                    return JsonParser.parseString(text).getAsJsonObject();
                } catch (RuntimeException e) {
                    throw new BackendException("Resposta inesperada do servidor de login.");
                }
            }
            String message = describeError(text, response.code());
            if (expiredOnRejection && response.code() >= 400 && response.code() < 500) {
                throw new SessionExpiredException(message);
            }
            throw new BackendException(message);
        } catch (BackendException e) {
            throw e;
        } catch (UnknownHostException | ConnectException | SocketTimeoutException e) {
            throw new BackendException("Não consegui falar com o servidor de login. Verifique sua internet.");
        }
    }

    private static Session parseSession(JsonObject response, String fallbackEmail) throws IOException {
        try {
            String access = response.get("access_token").getAsString();
            String refresh = response.get("refresh_token").getAsString();
            long expiresIn = response.has("expires_in") ? response.get("expires_in").getAsLong() : 3600;
            String email = fallbackEmail;
            if (response.has("user") && response.get("user").isJsonObject()
                    && response.getAsJsonObject("user").has("email")) {
                email = response.getAsJsonObject("user").get("email").getAsString();
            }
            return new Session(access, refresh, System.currentTimeMillis() / 1000 + expiresIn, email);
        } catch (RuntimeException e) {
            throw new BackendException("Resposta inesperada do servidor de login.");
        }
    }


    static String describeError(String body, int httpCode) {
        String code = "";
        String message = "";
        try {
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            if (json.has("error_code")) code = json.get("error_code").getAsString();
            else if (json.has("error")) code = json.get("error").getAsString();
            if (json.has("msg")) message = json.get("msg").getAsString();
            else if (json.has("error_description")) message = json.get("error_description").getAsString();
            else if (json.has("message")) message = json.get("message").getAsString();
        } catch (RuntimeException ignored) {
        }
        switch (code) {
            case "invalid_credentials":
            case "invalid_grant":
                return "E-mail ou senha incorretos.";
            case "email_not_confirmed":
                return "Confirme seu e-mail (veja a caixa de entrada) antes de entrar.";
            case "user_already_exists":
            case "email_exists":
                return "Este e-mail já tem cadastro. Entre com a sua senha.";
            case "weak_password":
                return "Senha fraca. Use pelo menos 8 caracteres.";
            case "validation_failed":
            case "email_address_invalid":
                return "Digite um e-mail válido.";
            case "over_request_rate_limit":
            case "over_email_send_rate_limit":
                return "Muitas tentativas. Aguarde um pouco e tente de novo.";
            case "signup_disabled":
                return "O cadastro está desativado neste momento.";
            default:
                break;
        }
        String lower = message.toLowerCase();
        if (lower.contains("invalid login credentials")) return "E-mail ou senha incorretos.";
        if (lower.contains("already registered")) return "Este e-mail já tem cadastro. Entre com a sua senha.";
        return "Não foi possível concluir (erro " + httpCode + "). Tente novamente.";
    }
}
