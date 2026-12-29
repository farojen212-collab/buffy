package com.buffy.assistant;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** HTTP helpers for OpenAI-compatible chat and media APIs. */
public final class Api {

    public static final int MAX_RESPONSE_BYTES = 12 * 1024 * 1024;
    public static final int MAX_REQUEST_BYTES = 24 * 1024 * 1024;

    private Api() { }

    public static class Res {
        public int status;
        public String text;
    }

    public static class HttpException extends IOException {
        public HttpException(String message) {
            super(message);
        }
    }

    public static Res request(String method, String url, String apiKey, String bodyJson) {
        HttpURLConnection conn = null;
        int status = -1;
        String text = "";
        try {
            if (url == null) throw new IllegalArgumentException("bad request");
            if (!url.startsWith("https://") && !url.startsWith("http://")) {
                throw new IllegalArgumentException("unsupported url");
            }
            if (url.length() > 2048) throw new IllegalArgumentException("url too long");
            String m = "GET".equalsIgnoreCase(method) ? "GET" : "POST";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod(m);
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(180000);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Accept", "application/json");
            if (apiKey != null && !apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            if ("POST".equals(m)) {
                String body = bodyJson == null ? "" : bodyJson;
                if (body.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_BYTES) {
                    throw new IllegalArgumentException("request too large");
                }
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
            }
            status = conn.getResponseCode();
            InputStream stream = status >= 200 && status < 400 ? conn.getInputStream() : conn.getErrorStream();
            text = stream == null ? "" : readLimited(stream);
        } catch (Exception e) {
            status = -1;
            text = e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
        Res r = new Res();
        r.status = status;
        r.text = text;
        return r;
    }

    public static String readLimited(InputStream in) throws IOException {
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = stream.read(buf)) != -1) {
                int room = MAX_RESPONSE_BYTES - out.size();
                if (room <= 0) break;
                out.write(buf, 0, Math.min(n, room));
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    public static JSONObject parseJson(String text) {
        try {
            return new JSONObject(text == null ? "{}" : text);
        } catch (Exception e) {
            return null;
        }
    }

    /** Error message for a non-2xx response. */
    public static String httpError(Res res) {
        String detail = "";
        JSONObject data = parseJson(res.text);
        if (data != null) {
            Object err = data.opt("error");
            if (err instanceof JSONObject) {
                detail = ((JSONObject) err).optString("message", "");
            } else if (err instanceof String) {
                detail = (String) err;
            }
        }
        if (detail.isEmpty()) {
            detail = res.text == null ? "" : res.text;
            if (detail.length() > 200) detail = detail.substring(0, 200);
        }
        if (detail.length() > 220) detail = detail.substring(0, 220);
        return "HTTP " + res.status + (detail.isEmpty() ? "" : " — " + detail);
    }

    /** Parses an OpenAI chat response body (SSE stream or plain JSON) into the full text. */
    public static String parseChatBody(int status, String body, String lang) throws IOException {
        if (status < 0) throw new IOException(body == null || body.isEmpty() ? I18n.t(lang, "nativeConnFail") : body);
        if (status < 200 || status >= 400) throw new IOException(httpErrorText(status, body));
        String raw = body == null ? "" : body.trim();
        StringBuilder full = new StringBuilder();
        if (raw.startsWith("data:") || raw.contains("\ndata:")) {
            for (String line : raw.split("\n")) {
                String t = line.trim();
                if (!t.startsWith("data:")) continue;
                String dataStr = t.substring(5).trim();
                if (dataStr.equals("[DONE]")) continue;
                try {
                    JSONObject json = new JSONObject(dataStr);
                    JSONArray choices = json.optJSONArray("choices");
                    if (choices == null || choices.length() == 0) continue;
                    JSONObject delta = choices.optJSONObject(0).optJSONObject("delta");
                    if (delta == null) delta = choices.optJSONObject(0).optJSONObject("message");
                    if (delta == null) continue;
                    String piece = delta.optString("content", "");
                    if (!piece.isEmpty()) full.append(piece);
                } catch (Exception ignored) { }
            }
        } else {
            JSONObject json = parseJson(raw);
            if (json != null) {
                JSONArray choices = json.optJSONArray("choices");
                if (choices != null && choices.length() > 0) {
                    JSONObject c0 = choices.optJSONObject(0);
                    JSONObject msg = c0 == null ? null : c0.optJSONObject("message");
                    if (msg != null) full.append(msg.optString("content", ""));
                }
            }
        }
        if (full.length() == 0) throw new IOException(I18n.t(lang, "emptyReply"));
        return full.toString();
    }

    private static String httpErrorText(int status, String body) {
        String detail = "";
        try {
            JSONObject d = new JSONObject(body == null ? "{}" : body);
            Object err = d.opt("error");
            if (err instanceof JSONObject) detail = ((JSONObject) err).optString("message", "");
            else if (err instanceof String) detail = (String) err;
        } catch (Exception e) {
            detail = body == null ? "" : body;
        }
        if (detail.length() > 220) detail = detail.substring(0, 220);
        return "HTTP " + status + (detail.isEmpty() ? "" : " — " + detail);
    }

    /** Calls a chat completion endpoint and returns the assistant text. */
    public static String chat(String url, String apiKey, JSONObject payload, String lang) throws IOException {
        Res res = request("POST", url, apiKey, payload.toString());
        return parseChatBody(res.status, res.text, lang);
    }

    /** Downloads a URL into memory (for images). */
    public static byte[] downloadBytes(String url, String apiKey, int timeoutMs) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(timeoutMs);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "BuffyApp");
            if (apiKey != null && !apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            int status = conn.getResponseCode();
            if (status < 200 || status >= 400) throw new IOException("HTTP " + status);
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    if (out.size() > 24 * 1024 * 1024) throw new IOException("file too large");
                }
                return out.toByteArray();
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Extracts plain text from a fetch-style error result. */
    public static String errorMessage(Res res, String lang) {
        if (res.status < 0) return res.text == null || res.text.isEmpty() ? I18n.t(lang, "nativeConnFail") : res.text;
        return httpError(res);
    }

    public static String joinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(l);
        }
        return sb.toString();
    }

    public static List<String> splitLines(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String l : s.replace("\r", "").split("\n")) out.add(l);
        return out;
    }
}
