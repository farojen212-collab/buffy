package com.buffy.assistant;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Checks GitHub Releases for updates, then downloads and installs the APK. */
public final class UpdateManager {

    private static final String REPO = "farojen212-collab/buffy-assistant";
    private static final String RELEASES_API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final long MAX_UPDATE_BYTES = 200L * 1024 * 1024;
    private static final ExecutorService POOL = Executors.newCachedThreadPool();

    private UpdateManager() { }

    public static class Release {
        public String version;
        public String url;
        public String notes;
        public String page;
    }

    public interface CheckCb {
        /** Callback on the UI thread. rel is null when the check failed. */
        void done(Release rel, boolean newer);
    }

    public interface StatusCb {
        /** Callback on the UI thread. kind: downloading/progress/installing/permission/error/done */
        void status(String kind, String detail);
    }

    private static void onUi(Activity act, Runnable r) {
        if (act == null || act.isFinishing()) return;
        act.runOnUiThread(r);
    }

    public static String appVersion(Context ctx) {
        try {
            String v = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
            return v == null ? "0" : v;
        } catch (Exception e) {
            return "0";
        }
    }

    public static int cmpVersion(String a, String b) {
        String[] pa = String.valueOf(a).replaceAll("^[vV]", "").split("[.\\-+]");
        String[] pb = String.valueOf(b).replaceAll("^[vV]", "").split("[.\\-+]");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = 0;
            int vb = 0;
            try { if (i < pa.length) va = Integer.parseInt(pa[i]); } catch (Exception ignored) { }
            try { if (i < pb.length) vb = Integer.parseInt(pb[i]); } catch (Exception ignored) { }
            if (va != vb) return va > vb ? 1 : -1;
        }
        return 0;
    }

    public static void check(final Activity act, final CheckCb cb) {
        final Context app = act.getApplicationContext();
        POOL.execute(() -> {
            Release rel = null;
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(RELEASES_API).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setUseCaches(false);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "BuffyApp/" + appVersion(app));
                int status = conn.getResponseCode();
                String body = "";
                if (status >= 200 && status < 400) {
                    try (InputStream in = conn.getInputStream()) {
                        body = Api.readLimited(in);
                    }
                }
                conn.disconnect();
                if (status >= 200 && status < 400) {
                    JSONObject data = new JSONObject(body);
                    String tag = data.optString("tag_name", "");
                    if (!tag.isEmpty()) {
                        rel = new Release();
                        rel.version = tag.replaceAll("^[vV]", "");
                        rel.notes = data.optString("body", "").trim();
                        rel.page = data.optString("html_url", "");
                        JSONArray assets = data.optJSONArray("assets");
                        if (assets != null) {
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject a = assets.optJSONObject(i);
                                if (a == null) continue;
                                String name = a.optString("name", "");
                                String u = a.optString("browser_download_url", "");
                                if (name.toLowerCase().endsWith(".apk") && !u.isEmpty()) {
                                    rel.url = u;
                                    break;
                                }
                            }
                        }
                    }
                }
            } catch (Exception ignored) { }
            final Release frel = rel;
            final boolean newer = rel != null && cmpVersion(rel.version, appVersion(app)) > 0;
            onUi(act, () -> cb.done(frel, newer));
        });
    }

    /** Downloads the APK in the background and opens the system installer. */
    public static void downloadAndInstall(final Activity act, final String url, final StatusCb cb) {
        final Context app = act.getApplicationContext();
        if (url == null || !(url.startsWith("https://github.com/")
                || url.startsWith("https://objects.githubusercontent.com/"))) {
            cb.status("error", "bad-url");
            return;
        }
        if (!app.getPackageManager().canRequestPackageInstalls()) {
            cb.status("permission", "");
            try {
                act.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + app.getPackageName())));
            } catch (Exception ignored) { }
            return;
        }
        POOL.execute(() -> {
            File target = UpdateFilesProvider.fileFor(app);
            File dir = target.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            File tmp = new File(dir, UpdateFilesProvider.FILE_NAME + ".part");
            HttpURLConnection conn = null;
            try {
                onUi(act, () -> cb.status("downloading", ""));
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(60000);
                conn.setInstanceFollowRedirects(true);
                conn.setUseCaches(false);
                conn.setRequestProperty("Accept", "application/octet-stream");
                conn.setRequestProperty("User-Agent", "BuffyApp/" + appVersion(app));
                int status = conn.getResponseCode();
                if (status < 200 || status >= 400) throw new IOException("HTTP " + status);
                long total = conn.getContentLengthLong();
                if (total > MAX_UPDATE_BYTES) throw new IOException("file too large");
                long estimate = total > 0 ? total : 4L * 1024 * 1024;
                long done = 0;
                int lastBucket = -1;
                try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                        done += n;
                        if (done > MAX_UPDATE_BYTES) throw new IOException("file too large");
                        int pct = (int) Math.min(100, done * 100 / estimate);
                        if (pct / 10 != lastBucket) {
                            lastBucket = pct;
                            final String d = String.valueOf(pct);
                            onUi(act, () -> cb.status("progress", d));
                        }
                    }
                    out.flush();
                }
                if (done < 1024) throw new IOException("empty file");
                if (target.exists() && !target.delete()) throw new IOException("cannot replace file");
                if (!tmp.renameTo(target)) throw new IOException("cannot save file");
                onUi(act, () -> {
                    cb.status("installing", "");
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW);
                        i.setDataAndType(UpdateFilesProvider.uriFor(), "application/vnd.android.package-archive");
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        act.startActivity(i);
                    } catch (Exception e) {
                        cb.status("error", "install");
                    }
                });
            } catch (Exception e) {
                final String msg = e.getClass().getSimpleName() + ": " + e.getMessage();
                onUi(act, () -> cb.status("error", msg));
            } finally {
                if (conn != null) conn.disconnect();
                if (tmp.exists()) tmp.delete();
            }
        });
    }
}
