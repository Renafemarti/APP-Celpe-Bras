package br.com.celpebras.app.data.local;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class HistoryPreferences {

    private static final String PREFS_NAME = "celpebras_history";
    private static final String KEY_HISTORY = "simulations";

    private HistoryPreferences() {
    }

    public static void salvar(Context context, String reportJson) {

        if (reportJson == null || reportJson.isEmpty()) {
            return;
        }

        try {
            SharedPreferences prefs = context.getSharedPreferences(
                    PREFS_NAME,
                    Context.MODE_PRIVATE
            );

            JSONArray history = new JSONArray(
                    prefs.getString(KEY_HISTORY, "[]")
            );

            JSONObject item = new JSONObject();

            item.put("report", reportJson);
            item.put("timestamp", System.currentTimeMillis());

            JSONArray updatedHistory = new JSONArray();

            updatedHistory.put(item);

            for (int i = 0; i < history.length(); i++) {
                updatedHistory.put(history.getJSONObject(i));
            }

            prefs.edit()
                    .putString(KEY_HISTORY, updatedHistory.toString())
                    .apply();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static List<String> carregar(Context context) {

        List<String> reports = new ArrayList<>();

        try {
            SharedPreferences prefs = context.getSharedPreferences(
                    PREFS_NAME,
                    Context.MODE_PRIVATE
            );

            JSONArray history = new JSONArray(
                    prefs.getString(KEY_HISTORY, "[]")
            );

            for (int i = 0; i < history.length(); i++) {

                JSONObject item = history.getJSONObject(i);

                reports.add(item.getString("report"));
            }

        } catch (Exception e) {
            e.printStackTrace();
        }

        return reports;
    }

    public static long obterData(Context context, int position) {

        try {
            SharedPreferences prefs = context.getSharedPreferences(
                    PREFS_NAME,
                    Context.MODE_PRIVATE
            );

            JSONArray history = new JSONArray(
                    prefs.getString(KEY_HISTORY, "[]")
            );

            return history.getJSONObject(position)
                    .optLong("timestamp");

        } catch (Exception e) {
            return 0;
        }
    }
}
