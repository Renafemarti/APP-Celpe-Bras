package br.com.celpebras.app.data.model;

import com.google.gson.JsonObject;

public final class SessionConfig {
    public final String transport;
    public final String wsUrl;
    public final JsonObject setup;
    public final String kickoffText;
    public final int goalMinutes;

    public SessionConfig(String transport, String wsUrl, JsonObject setup, String kickoffText, int goalMinutes) {
        this.transport = transport;
        this.wsUrl = wsUrl;
        this.setup = setup;
        this.kickoffText = kickoffText;
        this.goalMinutes = goalMinutes;
    }

    public boolean isProxy() {
        return "proxy".equals(transport);
    }

    public static SessionConfig fromJson(JsonObject json) {
        if (!json.has("ws_url") || !json.has("setup")) {
            throw new IllegalArgumentException("Resposta do backend sem 'ws_url' ou 'setup'.");
        }
        return new SessionConfig(
                json.has("transport") ? json.get("transport").getAsString() : "direct",
                json.get("ws_url").getAsString(),
                json.getAsJsonObject("setup"),
                json.has("kickoff_text") ? json.get("kickoff_text").getAsString() : "Comece a conversa agora.",
                json.has("goal_minutes") ? json.get("goal_minutes").getAsInt() : 20);
    }
}
