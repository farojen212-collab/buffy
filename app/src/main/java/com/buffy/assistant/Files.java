package com.buffy.assistant;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Saves generated code and videos into the phone's shared folders. */
public final class Files {

    private Files() { }

    public static String saveText(Context ctx, String name, String mime, String content) throws Exception {
        if (content == null) throw new IllegalArgumentException("empty file");
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 8 * 1024 * 1024) throw new IOException("file too large");
        String safeName = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safeName.isEmpty() || safeName.startsWith(".")) safeName = "buffy-app.html";
        String m = (mime == null || mime.isEmpty()) ? "text/html" : mime;
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, safeName);
            values.put(MediaStore.Downloads.MIME_TYPE, m);
            values.put(MediaStore.Downloads.RELATIVE_PATH, "Download/Buffy");
            ContentResolver resolver = ctx.getContentResolver();
            Uri target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (target == null) throw new IOException("cannot create file");
            try (OutputStream out = resolver.openOutputStream(target)) {
                if (out == null) throw new IOException("cannot open output");
                out.write(bytes);
                out.flush();
            }
            return "Download/Buffy/" + safeName;
        }
        File dir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Buffy");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("cannot create folder");
        File outFile = new File(dir, safeName);
        try (OutputStream out = new FileOutputStream(outFile)) {
            out.write(bytes);
            out.flush();
        }
        return outFile.getAbsolutePath();
    }

    public static String saveVideo(Context ctx, String url, String apiKey) throws Exception {
        if (url == null || !url.startsWith("https://")) throw new IllegalArgumentException("unsupported url");
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(180000);
            conn.setInstanceFollowRedirects(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "BuffyApp");
            if (apiKey != null && !apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            int status = conn.getResponseCode();
            if (status < 200 || status >= 400) throw new IOException("HTTP " + status);
            String fileName = "buffy-" + System.currentTimeMillis() + ".mp4";
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Video.Media.DISPLAY_NAME, fileName);
                values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Buffy");
                ContentResolver resolver = ctx.getContentResolver();
                Uri target = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                if (target == null) throw new IOException("cannot create file");
                try (InputStream in = conn.getInputStream(); OutputStream out = resolver.openOutputStream(target)) {
                    if (out == null) throw new IOException("cannot open output");
                    copyLimited(in, out);
                }
                return "Movies/Buffy/" + fileName;
            }
            File dir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Buffy");
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("cannot create folder");
            File outFile = new File(dir, fileName);
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(outFile)) {
                copyLimited(in, out);
            }
            return outFile.getAbsolutePath();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void copyLimited(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[32768];
        int n;
        long total = 0;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            total += n;
            if (total > 200L * 1024 * 1024) throw new IOException("file too large");
        }
        out.flush();
    }
}
