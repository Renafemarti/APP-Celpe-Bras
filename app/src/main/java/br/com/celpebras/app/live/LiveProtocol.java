package br.com.celpebras.app.live;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public final class LiveProtocol {
    public static final String INPUT_AUDIO_MIME = "audio/pcm;rate=16000";

    private LiveProtocol() {}

    public static String setupMessage(JsonObject setup, String resumeHandle) {
        JsonObject copy = setup.deepCopy();
        if (resumeHandle != null && !resumeHandle.isEmpty()) {
            JsonObject resumption = copy.has("sessionResumption") && copy.get("sessionResumption").isJsonObject()
                    ? copy.getAsJsonObject("sessionResumption")
                    : new JsonObject();
            resumption.addProperty("handle", resumeHandle);
            copy.add("sessionResumption", resumption);
        }
        JsonObject root = new JsonObject();
        root.add("setup", copy);
        return root.toString();
    }

    public static String audioMessage(byte[] pcm16k, int length) {
        JsonObject audio = new JsonObject();
        audio.addProperty("mimeType", INPUT_AUDIO_MIME);
        byte[] slice = length == pcm16k.length ? pcm16k : java.util.Arrays.copyOf(pcm16k, length);
        audio.addProperty("data", Base64.getEncoder().encodeToString(slice));
        JsonObject realtime = new JsonObject();
        realtime.add("audio", audio);
        JsonObject root = new JsonObject();
        root.add("realtimeInput", realtime);
        return root.toString();
    }

    public static String textMessage(String text) {
        JsonObject realtime = new JsonObject();
        realtime.addProperty("text", text);
        JsonObject root = new JsonObject();
        root.add("realtimeInput", realtime);
        return root.toString();
    }

    /** Resposta a uma chamada de função do modelo. */
    public static String toolResponseMessage(String id, String name, JsonObject response) {
        JsonObject call = new JsonObject();
        if (id != null) call.addProperty("id", id);
        call.addProperty("name", name);
        call.add("response", response);
        JsonArray calls = new JsonArray();
        calls.add(call);
        JsonObject toolResponse = new JsonObject();
        toolResponse.add("functionResponses", calls);
        JsonObject root = new JsonObject();
        root.add("toolResponse", toolResponse);
        return root.toString();
    }

    public static String audioStreamEndMessage() {
        JsonObject realtime = new JsonObject();
        realtime.addProperty("audioStreamEnd", true);
        JsonObject root = new JsonObject();
        root.add("realtimeInput", realtime);
        return root.toString();
    }

    public static List<LiveEvent> parse(String json) {
        List<LiveEvent> events = new ArrayList<>();
        JsonElement parsed = JsonParser.parseString(json);
        if (!parsed.isJsonObject()) return events;
        JsonObject root = parsed.getAsJsonObject();

        if (root.has("error")) {
            events.add(LiveEvent.text(LiveEvent.Type.ERROR, root.get("error").toString()));
            return events;
        }
        if (root.has("setupComplete")) {
            events.add(LiveEvent.of(LiveEvent.Type.SETUP_COMPLETE));
        }
        if (root.has("sessionResumptionUpdate") && root.get("sessionResumptionUpdate").isJsonObject()) {
            JsonObject update = root.getAsJsonObject("sessionResumptionUpdate");
            boolean resumable = update.has("resumable") && update.get("resumable").getAsBoolean();
            if (resumable && update.has("newHandle") && !update.get("newHandle").isJsonNull()) {
                String handle = update.get("newHandle").getAsString();
                if (!handle.isEmpty()) events.add(LiveEvent.text(LiveEvent.Type.RESUMPTION_HANDLE, handle));
            }
        }
        if (root.has("toolCall") && root.get("toolCall").isJsonObject()) {
            JsonObject toolCall = root.getAsJsonObject("toolCall");
            if (toolCall.has("functionCalls") && toolCall.get("functionCalls").isJsonArray()) {
                for (JsonElement element : toolCall.getAsJsonArray("functionCalls")) {
                    if (!element.isJsonObject()) continue;
                    JsonObject call = element.getAsJsonObject();
                    String id = call.has("id") && !call.get("id").isJsonNull() ? call.get("id").getAsString() : null;
                    String name = call.has("name") && !call.get("name").isJsonNull() ? call.get("name").getAsString() : "";
                    events.add(LiveEvent.toolCall(id, name));
                }
            }
        }
        if (root.has("goAway")) {
            events.add(LiveEvent.of(LiveEvent.Type.GO_AWAY));
        }
        if (root.has("serverContent") && root.get("serverContent").isJsonObject()) {
            parseServerContent(root.getAsJsonObject("serverContent"), events);
        }
        return events;
    }

    private static void parseServerContent(JsonObject content, List<LiveEvent> events) {
        if (flag(content, "interrupted")) {
            events.add(LiveEvent.of(LiveEvent.Type.INTERRUPTED));
        }
        String input = transcription(content, "inputTranscription");
        if (input != null) events.add(LiveEvent.text(LiveEvent.Type.INPUT_TEXT, input));

        JsonElement modelTurn = content.get("modelTurn");
        if (modelTurn != null && modelTurn.isJsonObject() && modelTurn.getAsJsonObject().has("parts")) {
            JsonArray parts = modelTurn.getAsJsonObject().getAsJsonArray("parts");
            for (JsonElement partElement : parts) {
                if (!partElement.isJsonObject()) continue;
                JsonObject part = partElement.getAsJsonObject();
                if (part.has("inlineData") && part.get("inlineData").isJsonObject()) {
                    JsonObject inline = part.getAsJsonObject("inlineData");
                    if (inline.has("data")) {
                        events.add(LiveEvent.audio(Base64.getDecoder().decode(inline.get("data").getAsString())));
                    }
                }
            }
        }

        String output = transcription(content, "outputTranscription");
        if (output != null) events.add(LiveEvent.text(LiveEvent.Type.OUTPUT_TEXT, output));

        if (flag(content, "turnComplete")) {
            events.add(LiveEvent.of(LiveEvent.Type.TURN_COMPLETE));
        }
    }

    private static boolean flag(JsonObject obj, String name) {
        return obj.has(name) && obj.get(name).isJsonPrimitive() && obj.get(name).getAsBoolean();
    }

    private static String transcription(JsonObject content, String name) {
        JsonElement element = content.get(name);
        if (element == null || !element.isJsonObject()) return null;
        JsonObject obj = element.getAsJsonObject();
        if (!obj.has("text") || obj.get("text").isJsonNull()) return null;
        return obj.get("text").getAsString();
    }
}
