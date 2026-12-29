package com.buffy.assistant;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Shows the result of running generated code: HTML/SVG/JS preview or Termux console. */
public class RunnerActivity extends Activity {

    public static final String EXTRA_KIND = "kind";
    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_LANG = "lang";

    private static final int C_BG = 0xFF0B0B10;
    private static final int C_PANEL = 0xFF12121A;
    private static final int C_PANEL2 = 0xFF171722;
    private static final int C_BORDER = 0xFF262636;
    private static final int C_TEXT = 0xFFECECF5;
    private static final int C_MUTED = 0xFF8C8CA6;
    private static final int C_ACCENT = 0xFF8B7CFF;
    private static final int C_RED = 0xFFFF6B7A;
    private static final int C_YELLOW = 0xFFFFC857;

    private WebView web;
    private TextView console;
    private TextView status;
    private TextView note;
    private ScrollView consoleScroll;
    private LinearLayout noteBox;

    private String kind;
    private String code;
    private String lang;
    private String sessionId;
    private int errors;
    private boolean sessionDone;
    private TermuxRunner termux;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int fill, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private TextView btn(String text, int textColor, int bg, int stroke) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextColor(textColor);
        b.setTextSize(13);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(7), dp(12), dp(7));
        b.setBackground(round(bg, 10, stroke));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private String t(String key) {
        return I18n.t(I18n.resolve("system", I18n.systemLang()), key);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(C_BG);
        getWindow().setNavigationBarColor(C_BG);
        kind = getIntent().getStringExtra(EXTRA_KIND);
        code = getIntent().getStringExtra(EXTRA_CODE);
        lang = getIntent().getStringExtra(EXTRA_LANG);
        if (kind == null) kind = "html";
        if (code == null) code = "";
        sessionId = "run" + System.currentTimeMillis();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setFitsSystemWindows(true);

        // Header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(12), dp(10), dp(12), dp(10));
        head.setBackgroundColor(C_PANEL);
        TextView title = new TextView(this);
        title.setTextColor(C_TEXT);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setText("termux".equals(kind) ? t("runnerTermux") + " · " + lang
                : "js".equals(kind) ? t("runnerConsole") : t("runnerPreview"));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView reload = btn("↻", C_TEXT, C_PANEL2, C_BORDER);
        reload.setContentDescription("Reload");
        head.addView(reload, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView save = btn(t("saveFile"), C_TEXT, C_PANEL2, C_BORDER);
        if ("termux".equals(kind) || "js".equals(kind)) save.setVisibility(View.GONE);
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.setMargins(dp(8), 0, 0, 0);
        head.addView(save, saveLp);

        TextView close = btn("✕", C_TEXT, C_PANEL2, C_BORDER);
        close.setContentDescription("Close");
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.setMargins(dp(8), 0, 0, 0);
        head.addView(close, closeLp);
        root.addView(head);

        // Note box with optional action buttons
        ScrollView noteScroll = new ScrollView(this);
        noteBox = new LinearLayout(this);
        noteBox.setOrientation(LinearLayout.VERTICAL);
        noteBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        note = new TextView(this);
        note.setTextColor(C_TEXT);
        note.setTextSize(13);
        noteBox.addView(note);
        noteScroll.addView(noteBox);
        noteScroll.setVisibility(View.GONE);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.setMargins(dp(10), dp(10), dp(10), 0);
        root.addView(noteScroll, noteLp);

        // Web preview (hidden in termux mode)
        web = new WebView(this);
        web.setBackgroundColor(C_BG);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setSupportZoom(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(false);
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "BuffyRunner");
        if ("termux".equals(kind)) web.setVisibility(View.GONE);
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Console
        if ("termux".equals(kind) || "js".equals(kind)) {
            LinearLayout consoleHead = new LinearLayout(this);
            consoleHead.setOrientation(LinearLayout.HORIZONTAL);
            consoleHead.setPadding(dp(12), dp(8), dp(12), dp(4));
            TextView ch = new TextView(this);
            ch.setText(t("runnerConsole"));
            ch.setTextColor(C_MUTED);
            ch.setTextSize(12);
            consoleHead.addView(ch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            status = new TextView(this);
            status.setTextColor(C_MUTED);
            status.setTextSize(12);
            consoleHead.addView(status);
            root.addView(consoleHead);
            if ("js".equals(kind)) {
                ViewGroup.LayoutParams lp = web.getLayoutParams();
                lp.height = 0;
                ((LinearLayout.LayoutParams) lp).weight = 1f;
                web.setLayoutParams(lp);
            }
            consoleScroll = new ScrollView(this);
            consoleScroll.setBackgroundColor(C_PANEL);
            consoleScroll.setPadding(dp(12), dp(8), dp(12), dp(8));
            console = new TextView(this);
            console.setTextColor(C_TEXT);
            console.setTextSize(12);
            console.setTypeface(Typeface.MONOSPACE);
            console.setTextIsSelectable(true);
            consoleScroll.addView(console);
            root.addView(consoleScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        } else {
            status = new TextView(this);
            status.setTextColor(C_MUTED);
            status.setTextSize(12);
            status.setPadding(dp(12), dp(6), dp(12), dp(6));
            root.addView(status);
        }

        setContentView(root);

        reload.setOnClickListener(v -> {
            if ("termux".equals(kind)) runTermux();
            else loadPreview();
        });
        close.setOnClickListener(v -> finish());
        save.setOnClickListener(v -> saveCurrent(save));

        if ("termux".equals(kind)) {
            termux = new TermuxRunner(this);
            runTermux();
        } else {
            loadPreview();
        }
    }

    @Override
    protected void onDestroy() {
        if (termux != null) termux.destroy();
        if (web != null) {
            web.stopLoading();
            web.removeJavascriptInterface("BuffyRunner");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    private void saveCurrent(final TextView saveBtn) {
        String name = "svg".equals(kind) ? "buffy-image.svg" : "buffy-app.html";
        String mime = "svg".equals(kind) ? "image/svg+xml" : "text/html";
        saveBtn.setEnabled(false);
        new Thread(() -> {
            try {
                final String path = Files.saveText(this, name, mime, code);
                runOnUiThread(() -> {
                    saveBtn.setEnabled(true);
                    showNote(I18n.t(I18n.resolve("system", I18n.systemLang()), "savedFile", "path", path), null);
                });
            } catch (final Exception e) {
                runOnUiThread(() -> {
                    saveBtn.setEnabled(true);
                    showNote(I18n.t(I18n.resolve("system", I18n.systemLang()), "saveFailed", "err", String.valueOf(e.getMessage())), null);
                });
            }
        }).start();
    }

    /* ---------- Preview ---------- */

    private void loadPreview() {
        errors = 0;
        sessionDone = false;
        sessionId = "run" + System.currentTimeMillis();
        if ("termux".equals(kind)) return;
        status.setText(t("running"));
        String doc = buildDoc(code, kind, sessionId);
        web.loadDataWithBaseURL("https://appassets.androidplatform.net/", doc, "text/html", "utf-8", null);
        if (!"js".equals(kind)) {
            web.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView view, String url) {
                    view.postDelayed(() -> finishSession(false), 1500);
                }
            });
        }
        web.postDelayed(() -> finishSession(true), 9000);
    }

    private void finishSession(boolean timeout) {
        if (sessionDone) return;
        sessionDone = true;
        status.setText(errors > 0
                ? I18n.t(I18n.resolve("system", I18n.systemLang()), "runnerErrors", "n", errors)
                : I18n.t(I18n.resolve("system", I18n.systemLang()), "runnerOk"));
    }

    private String buildDoc(String code, String kind, String id) {
        String shim = "<script>" + runnerShim(id) + "<\\/script>";
        if ("js".equals(kind)) {
            String safe = code.replaceAll("(?i)</script", "<\\\\/script");
            return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" + shim
                    + "<script>try{" + safe
                    + "\n}catch(e){console.error(e && e.message ? e.message : String(e));}<\\/script></head><body></body></html>";
        }
        if ("svg".equals(kind)) {
            return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;height:100%;display:grid;place-items:center;background:#101522}</style>"
                    + shim + "</head><body>" + code + "</body></html>";
        }
        String doc = code;
        if (doc.matches("(?is).*<head[^>]*>.*")) {
            return doc.replaceFirst("(?i)<head[^>]*>", "$0" + shim);
        }
        if (doc.matches("(?is).*<html[^>]*>.*")) {
            return doc.replaceFirst("(?i)<html[^>]*>", "$0" + shim);
        }
        if (doc.matches("(?is).*<!doctype[^>]*>.*")) {
            return doc.replaceFirst("(?i)<!doctype[^>]*>", "$0" + shim);
        }
        return shim + doc;
    }

    private String runnerShim(String id) {
        return "(function(){var id=" + org.json.JSONObject.quote(id) + ";"
                + "function send(kind,text){try{BuffyRunner.log(kind,String(text).slice(0,4000));}catch(e){}}"
                + "function fmt(a){var o=[];for(var i=0;i<a.length;i++){var x=a[i];if(typeof x===\"string\")o.push(x);else{try{o.push(JSON.stringify(x));}catch(e){o.push(String(x));}}}return o.join(\" \");}"
                + "var levels=[\"log\",\"info\",\"warn\",\"error\"];"
                + "for(var i=0;i<levels.length;i++){(function(lv,orig){console[lv]=function(){send(lv===\"warn\"?\"warn\":(lv===\"error\"?\"error\":\"log\"),fmt(arguments));try{return orig.apply(console,arguments);}catch(e){}};})(levels[i],console[levels[i]]||function(){});}"
                + "window.onerror=function(msg,src,line,col,err){send(\"error\",(err&&err.message?err.message:msg)+(line?\" (line \"+line+\")\":\"\"));return false;};"
                + "window.addEventListener(\"unhandledrejection\",function(e){var r=e.reason;send(\"error\",\"Unhandled promise: \"+(r&&r.message?r.message:String(r)));});"
                + "})();";
    }

    private class Bridge {
        @JavascriptInterface
        public void log(final String lk, final String text) {
            runOnUiThread(() -> {
                if (!sessionId.equals(peekSessionId())) return;
                String k = lk == null ? "log" : lk;
                if ("error".equals(k)) errors++;
                logLine(k, text == null ? "" : text);
            });
        }
    }

    private String peekSessionId() {
        return sessionId;
    }

    /* ---------- Termux console ---------- */

    private void runTermux() {
        if ("js".equals(kind) || "html".equals(kind) || "svg".equals(kind)) return;
        if (console != null) console.setText("");
        status.setText(t("running"));
        hideNote();
        logLine("log", t("termuxSent"));
        sessionDone = false;
        final String before = sessionId;
        web.postDelayed(() -> {
            if (before.equals(sessionId) && !sessionDone) showNote(t("termuxHint"), null);
        }, 15000);
        termux.run(lang, code, (ok, stdout, stderr, exitCode, errmsg) -> runOnUiThread(() -> {
            if (isFinishing()) return;
            sessionDone = true;
            if (!ok) {
                if (termuxSetupNote(errmsg)) {
                    status.setText("");
                    return;
                }
                String m = String.valueOf(errmsg).replaceFirst("^START_FAILED:\\s*", "");
                logLine("error", m.isEmpty() ? "error" : m);
                status.setText(I18n.t(I18n.resolve("system", I18n.systemLang()), "runnerErrors", "n", 1));
                return;
            }
            String out = stdout == null ? "" : stdout.replace("\r", "").replaceAll("\\n+$", "");
            String err = stderr == null ? "" : stderr.replace("\r", "").replaceAll("\\n+$", "");
            if (!out.isEmpty()) for (String line : out.split("\n")) logLine("log", line);
            if (!err.isEmpty()) for (String line : err.split("\n")) logLine("error", line);
            boolean failed = false;
            if (exitCode != 0) {
                failed = true;
                logLine("error", I18n.t(I18n.resolve("system", I18n.systemLang()), "termuxExit", "n", exitCode));
                String low = (err + "\n" + out).toLowerCase();
                String kindLang = TermuxRunner.kindFor(lang);
                String pkg = "python".equals(kindLang) ? "python" : "node".equals(kindLang) ? "nodejs" : "";
                if (!pkg.isEmpty() && (exitCode == 127 || low.contains("command not found") || low.contains("no such file or directory"))) {
                    showNote(I18n.t(I18n.resolve("system", I18n.systemLang()), "termuxNeedsPkg", "cmd", "pkg install " + pkg), null);
                }
            }
            status.setText(failed ? I18n.t(I18n.resolve("system", I18n.systemLang()), "termuxExit", "n", exitCode)
                    : I18n.t(I18n.resolve("system", I18n.systemLang()), "runnerOk"));
        }));
    }

    private boolean termuxSetupNote(String errmsg) {
        String m = errmsg == null ? "" : errmsg;
        String low = m.toLowerCase();
        final String lang = I18n.resolve("system", I18n.systemLang());
        if ("NO_TERMUX".equals(m)) {
            showNote(I18n.t(lang, "termuxNoInstall"), new String[]{I18n.t(lang, "termuxInstallLink")},
                    v -> openUrl("https://github.com/termux/termux-app/releases"));
            return true;
        }
        if ("NO_PERMISSION".equals(m)) {
            showNote(I18n.t(lang, "termuxNoPermission"), new String[]{I18n.t(lang, "openAppSettings")},
                    v -> {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception ignored) { }
                    });
            return true;
        }
        if (low.contains("allow-external-apps") || low.contains("allow_external_apps")) {
            showNote(I18n.t(lang, "termuxExternalApps"), new String[]{I18n.t(lang, "openTermux")},
                    v -> {
                        try {
                            Intent i = getPackageManager().getLaunchIntentForPackage(TermuxRunner.TERMUX_PKG);
                            if (i != null) startActivity(i);
                        } catch (Exception ignored) { }
                    });
            return true;
        }
        if ("EMPTY_CODE".equals(m) || "CODE_TOO_LARGE".equals(m) || "NO_RESULT".equals(m)) {
            showNote(m, null);
            return true;
        }
        return false;
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) { }
    }

    private void showNote(String text, String[] actions) {
        showNote(text, actions, null);
    }

    private void showNote(String text, String[] actions, View.OnClickListener onClick) {
        noteBox.setVisibility(View.VISIBLE);
        note.setText(text == null ? "" : text);
        // remove old action row
        for (int i = noteBox.getChildCount() - 1; i >= 1; i--) noteBox.removeViewAt(i);
        if (actions != null && actions.length > 0) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(8), 0, 0);
            for (String a : actions) {
                TextView b = btn(a, C_TEXT, C_PANEL2, C_BORDER);
                b.setOnClickListener(onClick);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, dp(8), 0);
                row.addView(b, lp);
            }
            noteBox.addView(row);
        }
    }

    private void hideNote() {
        noteBox.setVisibility(View.GONE);
    }

    private void logLine(String lk, String text) {
        if (console == null) return;
        int color = "error".equals(lk) ? C_RED : "warn".equals(lk) ? C_YELLOW : C_TEXT;
        String prefix = "error".equals(lk) ? "✖ " : "warn".equals(lk) ? "⚠ " : "› ";
        SpannableStringBuilder sb = new SpannableStringBuilder(console.getText());
        if (sb.length() > 0) sb.append("\n");
        int start = sb.length();
        sb.append(prefix).append(text == null ? "" : text);
        sb.setSpan(new ForegroundColorSpan(color), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        console.setText(sb);
        if (consoleScroll != null) consoleScroll.post(() -> consoleScroll.fullScroll(View.FOCUS_DOWN));
    }
}
