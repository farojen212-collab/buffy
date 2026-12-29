package com.buffy.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Base64;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String APP_HOST = "appassets.androidplatform.net";
    private static final String START_URL = "https://" + APP_HOST + "/index.html";
    private static final String REPO = "farojen212-collab/buffy-assistant";
    private static final String RELEASES_API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final int MAX_RESPONSE_BYTES = 12 * 1024 * 1024;
    private static final int MAX_REQUEST_BYTES = 24 * 1024 * 1024;
    private static final int FILE_CHOOSER_REQUEST = 1001;
    private static final int TERMUX_PERMISSION_REQUEST = 1002;
    private static final int VOICE_PERMISSION_REQUEST = 1003;
    private static final int VOICE_REQUEST = 1004;
    private static final long MAX_UPDATE_BYTES = 200L * 1024 * 1024;

    /* Termux RUN_COMMAND API (https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent) */
    private static final String TERMUX_PKG = "com.termux";
    private static final String TERMUX_RUN_SERVICE = "com.termux.app.RunCommandService";
    private static final String TERMUX_RUN_ACTION = "com.termux.RUN_COMMAND";
    private static final String TERMUX_RUN_PERMISSION = "com.termux.permission.RUN_COMMAND";
    private static final String TERMUX_RESULT_ACTION = "com.buffy.assistant.TERMUX_RESULT";
    private static final String TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash";
    private static final String TERMUX_HOME = "/data/data/com.termux/files/home";
    private static final int MAX_TERMUX_CODE = 200000;

    private WebView webView;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private OnBackInvokedCallback backCallback;
    private ValueCallback<Uri[]> filePathCallback;
    private BroadcastReceiver termuxReceiver;
    private String pendingTermuxId;
    private String pendingTermuxLang;
    private String pendingTermuxCode;
    private int termuxRequestCode = 5000;
    private TextToSpeech tts;
    private boolean ttsReady;
    private String pendingSpeak;
    private String pendingSpeakLang;
    private String voiceLang = "";

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#060912"));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#060912"));
        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Keep content clear of the status bar, navigation bar and keyboard.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(false);
        s.setUseWideViewPort(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setUserAgentString(s.getUserAgentString() + " BuffyApp/" + appVersion());

        webView.addJavascriptInterface(new Bridge(), "AndroidBridge");
        registerTermuxReceiver();

        // File chooser for attaching images and videos from the device.
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                try {
                    Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(Intent.createChooser(intent, "Select image or video"),
                            FILE_CHOOSER_REQUEST);
                } catch (Exception e) {
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }
                return true;
            }
        });

        webView.setWebViewClient(new WebViewClient() {

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null || !APP_HOST.equals(uri.getHost())) return null;
                if (!"https".equalsIgnoreCase(uri.getScheme())) return notFound();

                String path = uri.getPath();
                if (path == null || path.isEmpty() || "/".equals(path)) path = "/index.html";
                if (path.contains("..")) return notFound();

                try {
                    InputStream in = getAssets().open("www" + path);
                    Map<String, String> headers = new HashMap<>();
                    headers.put("Cache-Control", "no-cache");
                    return new WebResourceResponse(mimeFor(path), isBinary(path) ? null : "utf-8",
                            200, "OK", headers, in);
                } catch (Exception e) {
                    return notFound();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null) return true;
                if ("https".equalsIgnoreCase(uri.getScheme()) && APP_HOST.equals(uri.getHost())) {
                    return false;
                }
                // External links: open in the system browser, never inside the app.
                if ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (Exception ignored) { }
                }
                return true;
            }
        });

        // Android 13+: use the modern back dispatcher (required from Android 16).
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = () -> handleBack();
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }

        if (savedInstanceState == null) {
            webView.loadUrl(START_URL);
        } else {
            webView.restoreState(savedInstanceState);
        }
    }

    private static boolean isBinary(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        return p.endsWith(".png") || p.endsWith(".jpg") || p.endsWith(".jpeg")
                || p.endsWith(".webp") || p.endsWith(".ico");
    }

    private static String mimeFor(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        if (p.endsWith(".html") || p.endsWith(".htm")) return "text/html";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".js")) return "application/javascript";
        if (p.endsWith(".json")) return "application/json";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        if (p.endsWith(".webp")) return "image/webp";
        if (p.endsWith(".woff2")) return "font/woff2";
        if (p.endsWith(".woff")) return "font/woff";
        return "application/octet-stream";
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                new HashMap<>(), new ByteArrayInputStream("Not found".getBytes(StandardCharsets.UTF_8)));
    }

    private void handleBack() {
        if (webView == null) {
            finish();
            return;
        }
        // Let the page close its modal or sidebar first.
        webView.evaluateJavascript(
                "(function(){try{return !!(window.__buffyHandleBack && window.__buffyHandleBack());}catch(e){return false;}})()",
                value -> {
                    if (!"true".equals(value)) finish();
                });
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        // Android 12 and older. Newer versions call handleBack() through the dispatcher.
        handleBack();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VOICE_REQUEST) {
            handleVoiceResult(resultCode, data);
            return;
        }
        if (requestCode != FILE_CHOOSER_REQUEST) return;
        ValueCallback<Uri[]> callback = filePathCallback;
        filePathCallback = null;
        if (callback == null) return;
        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                results = new Uri[count];
                for (int i = 0; i < count; i++) {
                    results[i] = data.getClipData().getItemAt(i).getUri();
                }
            } else if (data.getData() != null) {
                results = new Uri[]{data.getData()};
            }
        }
        callback.onReceiveValue(results);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == VOICE_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceIntent();
            } else {
                emitVoiceResult("", "DENIED");
            }
            return;
        }
        if (requestCode != TERMUX_PERMISSION_REQUEST) return;
        String id = pendingTermuxId;
        String lang = pendingTermuxLang;
        String code = pendingTermuxCode;
        pendingTermuxId = null;
        pendingTermuxLang = null;
        pendingTermuxCode = null;
        if (id == null) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startTermuxRun(id, lang, code);
        } else {
            emitTermuxResult(id, false, "", "", -1, "NO_PERMISSION");
        }
    }

    @Override
    protected void onDestroy() {
        if (termuxReceiver != null) {
            try { unregisterReceiver(termuxReceiver); } catch (Exception ignored) { }
            termuxReceiver = null;
        }
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
            backCallback = null;
        }
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
            tts = null;
            ttsReady = false;
        }
        pool.shutdownNow();
        if (webView != null) {
            webView.stopLoading();
            webView.setWebViewClient(new WebViewClient());
            webView.removeJavascriptInterface("AndroidBridge");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private String appVersion() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "0" : v;
        } catch (Exception e) {
            return "0";
        }
    }

    /* ---------- Native bridge: API calls without browser CORS limits ---------- */

    private final class Bridge {
        @JavascriptInterface
        public void chat(final String id, final String url, final String apiKey, final String body) {
            pool.execute(() -> handleChat(id, url, apiKey, body));
        }

        @JavascriptInterface
        public String getVersion() {
            return appVersion();
        }

        @JavascriptInterface
        public String getLanguage() {
            String code = Locale.getDefault().getLanguage();
            return code == null ? "" : code;
        }

        @JavascriptInterface
        public void checkUpdate() {
            pool.execute(MainActivity.this::handleCheckUpdate);
        }

        @JavascriptInterface
        public void downloadUpdate(final String url) {
            pool.execute(() -> handleUpdateDownload(url));
        }

        @JavascriptInterface
        public void request(final String id, final String method, final String url, final String apiKey, final String body) {
            pool.execute(() -> handleRequest(id, method, url, apiKey, body));
        }

        @JavascriptInterface
        public void saveVideo(final String id, final String url, final String apiKey) {
            pool.execute(() -> handleSaveVideo(id, url, apiKey));
        }

        @JavascriptInterface
        public void saveFile(final String id, final String name, final String mime, final String content) {
            pool.execute(() -> handleSaveFile(id, name, mime, content));
        }

        @JavascriptInterface
        public void runTermux(final String id, final String lang, final String code) {
            runOnUiThread(() -> handleTermuxRun(id, lang, code));
        }

        @JavascriptInterface
        public void openTermux() {
            runOnUiThread(() -> {
                try {
                    Intent i = getPackageManager().getLaunchIntentForPackage(TERMUX_PKG);
                    if (i != null) startActivity(i);
                } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void openAppSettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void startVoice(final String lang) {
            runOnUiThread(() -> handleStartVoice(lang));
        }

        @JavascriptInterface
        public void stopVoice() {
            // The system recognizer closes with RESULT_CANCELED; the page ignores stale results.
        }

        @JavascriptInterface
        public void speak(final String text, final String lang) {
            runOnUiThread(() -> handleSpeak(text, lang));
        }

        @JavascriptInterface
        public void stopSpeak() {
            runOnUiThread(() -> {
                pendingSpeak = null;
                if (tts != null) {
                    try { tts.stop(); } catch (Exception ignored) { }
                }
            });
        }
    }

    /* ---------- Voice input (system speech recognizer) and read aloud (TTS) ---------- */

    private void handleStartVoice(String lang) {
        voiceLang = lang == null ? "" : lang;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            try {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, VOICE_PERMISSION_REQUEST);
            } catch (Exception e) {
                emitVoiceResult("", "FAILED");
            }
            return;
        }
        startVoiceIntent();
    }

    private void startVoiceIntent() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeFor(voiceLang).toLanguageTag());
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeFor(voiceLang).toLanguageTag());
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            startActivityForResult(i, VOICE_REQUEST);
        } catch (ActivityNotFoundException e) {
            emitVoiceResult("", "UNSUPPORTED");
        } catch (Exception e) {
            emitVoiceResult("", "FAILED");
        }
    }

    private void handleVoiceResult(int resultCode, Intent data) {
        if (resultCode == RESULT_OK && data != null) {
            ArrayList<String> list = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (list != null && !list.isEmpty() && list.get(0) != null && !list.get(0).trim().isEmpty()) {
                emitVoiceResult(list.get(0), "");
            } else {
                emitVoiceResult("", "EMPTY");
            }
            return;
        }
        if (resultCode == RESULT_CANCELED) {
            emitVoiceResult("", "CANCELED");
        } else {
            emitVoiceResult("", "FAILED");
        }
    }

    private void emitVoiceResult(final String text, final String err) {
        final String js = "window.__buffyVoiceResult && window.__buffyVoiceResult("
                + JSONObject.quote(text == null ? "" : text) + ","
                + JSONObject.quote(err == null ? "" : err) + ")";
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(js, null);
        });
    }

    private static Locale localeFor(String lang) {
        String l = lang == null ? "" : lang.trim().toLowerCase(Locale.ROOT);
        switch (l) {
            case "fa": return new Locale("fa", "IR");
            case "en": return Locale.US;
            case "ar": return new Locale("ar", "SA");
            case "fr": return Locale.FRENCH;
            case "de": return Locale.GERMAN;
            case "ru": return new Locale("ru", "RU");
            case "he": return new Locale("he", "IL");
            default: return Locale.getDefault();
        }
    }

    private void handleSpeak(String text, String lang) {
        if (text == null || text.trim().isEmpty()) return;
        String clean = cleanForSpeech(text);
        if (clean.isEmpty()) return;
        if (clean.length() > 4000) clean = clean.substring(0, 4000);
        pendingSpeak = clean;
        pendingSpeakLang = lang == null ? "" : lang;
        if (tts == null) {
            try {
                tts = new TextToSpeech(this, status -> {
                    if (status != TextToSpeech.SUCCESS || tts == null) return;
                    ttsReady = true;
                    runOnUiThread(() -> {
                        if (pendingSpeak != null) {
                            String t = pendingSpeak;
                            String l = pendingSpeakLang;
                            pendingSpeak = null;
                            speakNow(t, l);
                        }
                    });
                });
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { emitSpeakDone(); }
                    @Override public void onError(String id) { emitSpeakDone(); }
                });
            } catch (Exception e) {
                tts = null;
                emitSpeakDone();
                return;
            }
        }
        if (ttsReady && tts != null) {
            String t = pendingSpeak;
            String l = pendingSpeakLang;
            pendingSpeak = null;
            if (t != null) speakNow(t, l);
        }
    }

    private void speakNow(String text, String lang) {
        if (tts == null) return;
        try {
            Locale loc = localeFor(lang);
            int res = tts.setLanguage(loc);
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault());
            }
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "buffy-" + System.currentTimeMillis());
        } catch (Exception e) {
            emitSpeakDone();
        }
    }

    private static String cleanForSpeech(String text) {
        String s = text.replaceAll("(?s)```.*?```", " ");
        s = s.replaceAll("`([^`]*)`", "$1");
        s = s.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", " ");
        s = s.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        s = s.replaceAll("[*_#>|]", " ");
        s = s.replaceAll("\\s+", " ");
        return s.trim();
    }

    private void emitSpeakDone() {
        final String js = "window.__buffySpeakDone && window.__buffySpeakDone()";
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(js, null);
        });
    }

    /* ---------- Run Python/Node/shell code through Termux ---------- */

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerTermuxReceiver() {
        termuxReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                handleTermuxResult(intent);
            }
        };
        IntentFilter filter = new IntentFilter(TERMUX_RESULT_ACTION);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(termuxReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(termuxReceiver, filter);
        }
    }

    private boolean isTermuxInstalled() {
        try {
            getPackageManager().getPackageInfo(TERMUX_PKG, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void handleTermuxRun(String id, String lang, String code) {
        if (id == null) return;
        if (code == null || code.trim().isEmpty()) {
            emitTermuxResult(id, false, "", "", -1, "EMPTY_CODE");
            return;
        }
        if (code.length() > MAX_TERMUX_CODE) {
            emitTermuxResult(id, false, "", "", -1, "CODE_TOO_LARGE");
            return;
        }
        if (!isTermuxInstalled()) {
            emitTermuxResult(id, false, "", "", -1, "NO_TERMUX");
            return;
        }
        if (checkSelfPermission(TERMUX_RUN_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            pendingTermuxId = id;
            pendingTermuxLang = lang;
            pendingTermuxCode = code;
            try {
                requestPermissions(new String[]{TERMUX_RUN_PERMISSION}, TERMUX_PERMISSION_REQUEST);
            } catch (Exception e) {
                pendingTermuxId = null;
                pendingTermuxLang = null;
                pendingTermuxCode = null;
                emitTermuxResult(id, false, "", "", -1, "NO_PERMISSION");
            }
            return;
        }
        startTermuxRun(id, lang, code);
    }

    private void startTermuxRun(String id, String lang, String code) {
        String l = lang == null ? "" : lang.trim().toLowerCase(Locale.ROOT);
        String ext;
        String runCmd;
        if (l.equals("python") || l.equals("py") || l.equals("python3")) {
            ext = "py";
            runCmd = "python main.py";
        } else if (l.equals("node") || l.equals("nodejs") || l.equals("mjs")) {
            ext = "js";
            runCmd = "node main.js";
        } else {
            ext = "sh";
            runCmd = "bash main.sh";
        }
        String b64;
        try {
            b64 = Base64.encodeToString(code.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        } catch (Exception e) {
            emitTermuxResult(id, false, "", "", -1, "START_FAILED: " + e.getMessage());
            return;
        }
        // The code goes through base64 so quotes, newlines and Unicode stay safe.
        String script = "export PATH=/data/data/com.termux/files/usr/bin:$PATH\n"
                + "cd " + TERMUX_HOME + " || exit 1\n"
                + "mkdir -p .buffy && cd .buffy\n"
                + "echo '" + b64 + "' | base64 -d > main." + ext + "\n"
                + runCmd + "\n";

        int reqCode = ++termuxRequestCode;
        try {
            Intent resultIntent = new Intent(TERMUX_RESULT_ACTION);
            resultIntent.setPackage(getPackageName());
            resultIntent.putExtra("id", id);
            int flags = PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pending = PendingIntent.getBroadcast(this, reqCode, resultIntent, flags);

            Intent i = new Intent();
            i.setClassName(TERMUX_PKG, TERMUX_RUN_SERVICE);
            i.setAction(TERMUX_RUN_ACTION);
            i.putExtra("com.termux.RUN_COMMAND_PATH", TERMUX_BASH);
            i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-c", script});
            i.putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_HOME);
            i.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
            i.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");
            i.putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", "Buffy code");
            i.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pending);
            startService(i);
        } catch (Exception e) {
            emitTermuxResult(id, false, "", "", -1, "START_FAILED: " + e.getMessage());
        }
    }

    private void handleTermuxResult(Intent intent) {
        if (intent == null) return;
        String id = intent.getStringExtra("id");
        if (id == null) return;
        Bundle bundle = intent.getBundleExtra("result");
        if (bundle == null) {
            emitTermuxResult(id, false, "", "", -1, "NO_RESULT");
            return;
        }
        String stdout = bundle.getString("stdout", "");
        String stderr = bundle.getString("stderr", "");
        int exitCode = bundle.getInt("exitCode", -1);
        int err = bundle.getInt("err", -1);
        String errmsg = bundle.getString("errmsg", "");
        boolean transportOk = (errmsg == null || errmsg.isEmpty()) && (err == -1 || err == 0);
        emitTermuxResult(id, transportOk,
                stdout == null ? "" : stdout,
                stderr == null ? "" : stderr,
                exitCode,
                errmsg == null ? "" : errmsg);
    }

    private void emitTermuxResult(final String id, final boolean ok, final String stdout,
                                  final String stderr, final int exitCode, final String errmsg) {
        final String js = "window.__buffyTermuxDone && window.__buffyTermuxDone("
                + JSONObject.quote(id == null ? "" : id) + ","
                + (ok ? "true" : "false") + ","
                + JSONObject.quote(stdout == null ? "" : stdout) + ","
                + JSONObject.quote(stderr == null ? "" : stderr) + ","
                + exitCode + ","
                + JSONObject.quote(errmsg == null ? "" : errmsg) + ")";
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(js, null);
        });
    }

    private void handleChat(String id, String url, String apiKey, String body) {
        int status = -1;
        String text = "";
        HttpURLConnection conn = null;
        try {
            if (url == null || body == null) throw new IllegalArgumentException("bad request");
            if (!url.startsWith("https://") && !url.startsWith("http://")) {
                throw new IllegalArgumentException("unsupported url");
            }
            if (url.length() > 2048) throw new IllegalArgumentException("url too long");
            if (body.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_BYTES) {
                throw new IllegalArgumentException("request too large");
            }

            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(180000);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "text/event-stream, application/json");
            if (apiKey != null && !apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            }

            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
                os.flush();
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

        final int finalStatus = status;
        final String finalText = text;
        runOnUiThread(() -> {
            if (webView == null) return;
            String js = "window.__buffyNativeDone && window.__buffyNativeDone("
                    + JSONObject.quote(id == null ? "" : id) + ","
                    + finalStatus + ","
                    + JSONObject.quote(finalText) + ")";
            webView.evaluateJavascript(js, null);
        });
    }

    /* ---------- Generic JSON request for media generation (no CORS in WebView) ---------- */

    private void handleRequest(String id, String method, String url, String apiKey, String body) {
        int status = -1;
        String text = "";
        HttpURLConnection conn = null;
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
                if (body == null || body.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_BYTES) {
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

        final int finalStatus = status;
        final String finalText = text;
        runOnUiThread(() -> {
            if (webView == null) return;
            String js = "window.__buffyHttpDone && window.__buffyHttpDone("
                    + JSONObject.quote(id == null ? "" : id) + ","
                    + finalStatus + ","
                    + JSONObject.quote(finalText) + ")";
            webView.evaluateJavascript(js, null);
        });
    }

    /* ---------- Save a generated video to the device ---------- */

    private void handleSaveVideo(String id, String url, String apiKey) {
        boolean ok = false;
        String message = "";
        HttpURLConnection conn = null;
        try {
            if (url == null || !url.startsWith("https://")) throw new IllegalArgumentException("unsupported url");
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(180000);
            conn.setInstanceFollowRedirects(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "BuffyApp/" + appVersion());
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
                ContentResolver resolver = getContentResolver();
                Uri target = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                if (target == null) throw new IOException("cannot create file");
                try (InputStream in = conn.getInputStream(); OutputStream out = resolver.openOutputStream(target)) {
                    if (out == null) throw new IOException("cannot open output");
                    copyLimited(in, out);
                }
                message = "Movies/Buffy/" + fileName;
            } else {
                File dir = new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Buffy");
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("cannot create folder");
                File outFile = new File(dir, fileName);
                try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(outFile)) {
                    copyLimited(in, out);
                }
                message = outFile.getAbsolutePath();
            }
            ok = true;
        } catch (Exception e) {
            message = e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
        final boolean finalOk = ok;
        final String finalMessage = message;
        runOnUiThread(() -> {
            if (webView == null) return;
            String js = "window.__buffyVideoSaved && window.__buffyVideoSaved("
                    + JSONObject.quote(id == null ? "" : id) + ","
                    + (finalOk ? "true" : "false") + ","
                    + JSONObject.quote(finalMessage) + ")";
            webView.evaluateJavascript(js, null);
        });
    }

    /* ---------- Save generated code (HTML/SVG) to the device ---------- */

    private void handleSaveFile(String id, String name, String mime, String content) {
        boolean ok = false;
        String message = "";
        try {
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
                ContentResolver resolver = getContentResolver();
                Uri target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (target == null) throw new IOException("cannot create file");
                try (OutputStream out = resolver.openOutputStream(target)) {
                    if (out == null) throw new IOException("cannot open output");
                    out.write(bytes);
                    out.flush();
                }
                message = "Download/Buffy/" + safeName;
            } else {
                File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Buffy");
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("cannot create folder");
                File outFile = new File(dir, safeName);
                try (OutputStream out = new FileOutputStream(outFile)) {
                    out.write(bytes);
                    out.flush();
                }
                message = outFile.getAbsolutePath();
            }
            ok = true;
        } catch (Exception e) {
            message = e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage());
        }
        final boolean finalOk = ok;
        final String finalMessage = message;
        runOnUiThread(() -> {
            if (webView == null) return;
            String js = "window.__buffyFileSaved && window.__buffyFileSaved("
                    + JSONObject.quote(id == null ? "" : id) + ","
                    + (finalOk ? "true" : "false") + ","
                    + JSONObject.quote(finalMessage) + ")";
            webView.evaluateJavascript(js, null);
        });
    }

    private static void copyLimited(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[32768];
        int n;
        long total = 0;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            total += n;
            if (total > MAX_UPDATE_BYTES) throw new IOException("file too large");
        }
        out.flush();
    }

    /* ---------- In-app updates from GitHub Releases ---------- */

    private void handleCheckUpdate() {
        int status = -1;
        String text = "";
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(RELEASES_API).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "BuffyApp/" + appVersion());

            status = conn.getResponseCode();
            InputStream stream = status >= 200 && status < 400 ? conn.getInputStream() : conn.getErrorStream();
            text = stream == null ? "" : readLimited(stream);
        } catch (Exception e) {
            status = -1;
            text = e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }

        final int finalStatus = status;
        final String finalText = text;
        runOnUiThread(() -> {
            if (webView == null) return;
            String js = "window.__buffyUpdateInfo && window.__buffyUpdateInfo("
                    + finalStatus + "," + JSONObject.quote(finalText) + ")";
            webView.evaluateJavascript(js, null);
        });
    }

    private void handleUpdateDownload(String url) {
        if (url == null || !(url.startsWith("https://github.com/")
                || url.startsWith("https://objects.githubusercontent.com/"))) {
            emitUpdateStatus("error", "bad-url");
            return;
        }

        // Installing an APK needs the "install unknown apps" permission on Android 8+.
        if (!getPackageManager().canRequestPackageInstalls()) {
            emitUpdateStatus("permission", "");
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) { }
            });
            return;
        }

        File target = UpdateFilesProvider.fileFor(this);
        File dir = target.getParentFile();
        if (dir != null && !dir.exists()) dir.mkdirs();
        File tmp = new File(dir, UpdateFilesProvider.FILE_NAME + ".part");

        emitUpdateStatus("downloading", "");
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(60000);
            conn.setInstanceFollowRedirects(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/octet-stream");
            conn.setRequestProperty("User-Agent", "BuffyApp/" + appVersion());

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
                        emitUpdateStatus("progress", String.valueOf(pct));
                    }
                }
                out.flush();
            }

            if (done < 1024) throw new IOException("empty file");
            if (target.exists() && !target.delete()) throw new IOException("cannot replace file");
            if (!tmp.renameTo(target)) throw new IOException("cannot save file");

            emitUpdateStatus("installing", "");
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW);
                    i.setDataAndType(UpdateFilesProvider.uriFor(), "application/vnd.android.package-archive");
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(i);
                } catch (Exception e) {
                    emitUpdateStatus("error", "install");
                }
            });
        } catch (Exception e) {
            emitUpdateStatus("error", e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()));
        } finally {
            if (conn != null) conn.disconnect();
            if (tmp.exists()) tmp.delete();
        }
    }

    private void emitUpdateStatus(String kind, String detail) {
        final String js = "window.__buffyUpdateStatus && window.__buffyUpdateStatus("
                + JSONObject.quote(kind == null ? "" : kind) + ","
                + JSONObject.quote(detail == null ? "" : detail) + ")";
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(js, null);
        });
    }

    private static String readLimited(InputStream in) throws Exception {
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
}
