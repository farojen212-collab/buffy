package com.buffy.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/** Saves settings and chat history on the device. */
public class Store {

    private static final String PREFS = "buffy_native";
    private static final String KEY_SETTINGS = "buffy.settings.v1";
    private static final String KEY_CHATS = "buffy.chats.v1";

    private final SharedPreferences sp;
    public JSONObject settings;
    public JSONArray chats;

    public Store(Context ctx) {
        sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        load();
    }

    public void load() {
        chats = new JSONArray();
        settings = defaultSettings();
        try {
            String c = sp.getString(KEY_CHATS, "");
            if (!c.isEmpty()) {
                JSONArray arr = new JSONArray(c);
                chats = arr;
            }
        } catch (Exception ignored) { }
        try {
            String s = sp.getString(KEY_SETTINGS, "");
            if (!s.isEmpty()) {
                JSONObject in = new JSONObject(s);
                JSONObject d = defaultSettings();
                JSONObject keys = in.optJSONObject("keys");
                d.put("keys", keys == null ? new JSONObject() : keys);
                for (String k : new String[]{"provider", "baseUrl", "model", "apiKey", "systemPrompt",
                        "language", "imageService", "imageModel", "videoModel", "openrouterKey"}) {
                    if (in.has(k) && !in.isNull(k)) d.put(k, in.optString(k, d.optString(k, "")));
                }
                d.put("buildMode", in.optBoolean("buildMode", false));
                settings = d;
            }
        } catch (Exception ignored) { }
    }

    public static JSONObject defaultSettings() {
        JSONObject s = new JSONObject();
        try {
            s.put("provider", "");
            s.put("baseUrl", "");
            s.put("model", "");
            s.put("apiKey", "");
            s.put("keys", new JSONObject());
            s.put("systemPrompt", "");
            s.put("language", "system");
            s.put("imageService", "pollinations");
            s.put("imageModel", "bytedance-seed/seedream-4.5");
            s.put("videoModel", "google/veo-3.1");
            s.put("openrouterKey", "");
            s.put("buildMode", false);
        } catch (Exception ignored) { }
        return s;
    }

    public void saveSettings() {
        try {
            sp.edit().putString(KEY_SETTINGS, settings.toString()).apply();
        } catch (Exception ignored) { }
    }

    public void saveChats() {
        try {
            sp.edit().putString(KEY_CHATS, chats.toString()).apply();
            return;
        } catch (Exception ignored) { }
        // Too much media for storage: drop attachments from history and retry.
        for (int i = 0; i < chats.length(); i++) {
            JSONObject chat = chats.optJSONObject(i);
            if (chat == null) continue;
            JSONArray msgs = chat.optJSONArray("messages");
            if (msgs == null) continue;
            for (int j = 0; j < msgs.length(); j++) {
                JSONObject m = msgs.optJSONObject(j);
                if (m != null) {
                    m.remove("images");
                    m.remove("frames");
                }
            }
        }
        try {
            sp.edit().putString(KEY_CHATS, chats.toString()).apply();
        } catch (Exception ignored) { }
    }
}
