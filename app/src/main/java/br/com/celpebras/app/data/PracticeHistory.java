package br.com.celpebras.app.data;

import android.content.Context;
import android.content.SharedPreferences;
import br.com.celpebras.app.data.model.EvaluationReport;
import br.com.celpebras.app.util.Progress;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

public final class PracticeHistory {
    public static final int MAX_ENTRIES = 100;

    private static final String PREFS = "practice_history";
    private static final String KEY_ENTRIES = "entries";

    public static final class Entry {
        public final long timestamp;
        public final EvaluationReport report;

        Entry(long timestamp, EvaluationReport report) {
            this.timestamp = timestamp;
            this.report = report;
        }
    }

    private static PracticeHistory instance;

    private final SharedPreferences prefs;

    private PracticeHistory(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized PracticeHistory get(Context context) {
        if (instance == null) instance = new PracticeHistory(context);
        return instance;
    }

    public synchronized void add(String reportJson) {
        try {
            EvaluationReport.fromJson(reportJson);
        } catch (RuntimeException e) {
            return;
        }
        JsonObject entry = new JsonObject();
        entry.addProperty("t", System.currentTimeMillis());
        entry.add("report", JsonParser.parseString(reportJson));

        JsonArray updated = new JsonArray();
        updated.add(entry);
        JsonArray old = readArray();
        for (int i = 0; i < old.size() && updated.size() < MAX_ENTRIES; i++) updated.add(old.get(i));
        prefs.edit().putString(KEY_ENTRIES, updated.toString()).apply();
    }

    public synchronized void replaceAll(JsonArray entries) {
        JsonArray valid = new JsonArray();
        for (JsonElement element : entries) {
            if (valid.size() >= MAX_ENTRIES) break;
            try {
                JsonObject object = element.getAsJsonObject();
                object.get("t").getAsLong();
                EvaluationReport.fromJson(object.get("report").toString());
                valid.add(object);
            } catch (RuntimeException ignored) {
                //entrada inválida pula
            }
        }
        prefs.edit().putString(KEY_ENTRIES, valid.toString()).apply();
    }

    public synchronized void clear() {
        prefs.edit().remove(KEY_ENTRIES).apply();
    }

    public synchronized List<Entry> all() {
        List<Entry> result = new ArrayList<>();
        for (JsonElement element : readArray()) {
            try {
                JsonObject object = element.getAsJsonObject();
                result.add(new Entry(
                        object.get("t").getAsLong(),
                        EvaluationReport.fromJson(object.get("report").toString())));
            } catch (RuntimeException ignored) {
            }
        }
        return result;
    }

    public int progressPercent() {
        List<Double> scores = new ArrayList<>();
        for (Entry entry : all()) scores.add(entry.report.notaFinal);
        return Progress.percent(scores);
    }

    private JsonArray readArray() {
        String raw = prefs.getString(KEY_ENTRIES, null);
        if (raw == null) return new JsonArray();
        try {
            JsonElement parsed = JsonParser.parseString(raw);
            return parsed.isJsonArray() ? parsed.getAsJsonArray() : new JsonArray();
        } catch (RuntimeException e) {
            return new JsonArray();
        }
    }
}
