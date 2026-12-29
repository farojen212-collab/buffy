package com.buffy.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Runs Python, Node and shell code on the phone through Termux. */
public class TermuxRunner {

    public static final String TERMUX_PKG = "com.termux";
    private static final String TERMUX_RUN_SERVICE = "com.termux.app.RunCommandService";
    private static final String TERMUX_RUN_ACTION = "com.termux.RUN_COMMAND";
    private static final String TERMUX_RUN_PERMISSION = "com.termux.permission.RUN_COMMAND";
    private static final String TERMUX_RESULT_ACTION = "com.buffy.assistant.TERMUX_RESULT";
    private static final String TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash";
    private static final String TERMUX_HOME = "/data/data/com.termux/files/home";
    private static final int MAX_CODE = 200000;
    private static final int PERMISSION_REQUEST = 1002;
    private static final AtomicInteger SEQ = new AtomicInteger(6000);

    public interface Listener {
        void onResult(boolean ok, String stdout, String stderr, int exitCode, String errmsg);
    }

    private final Activity act;
    private BroadcastReceiver receiver;
    private String pendingCode;
    private String pendingLang;
    private Listener pendingListener;
    private final Map<String, Listener> listeners = new HashMap<>();

    public TermuxRunner(Activity a) {
        this.act = a;
        register();
    }

    public static String kindFor(String lang) {
        String l = lang == null ? "" : lang.trim().toLowerCase();
        switch (l) {
            case "python": case "py": case "python3": return "python";
            case "node": case "nodejs": case "js": case "mjs": case "cjs": return "node";
            case "bash": case "sh": case "shell": case "zsh": return "bash";
            default: return null;
        }
    }

    private void register() {
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                handleResult(intent);
            }
        };
        IntentFilter filter = new IntentFilter(TERMUX_RESULT_ACTION);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                act.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                act.registerReceiver(receiver, filter);
            }
        } catch (Exception ignored) { }
    }

    public void destroy() {
        if (receiver != null) {
            try { act.unregisterReceiver(receiver); } catch (Exception ignored) { }
            receiver = null;
        }
    }

    public boolean isInstalled() {
        try {
            act.getPackageManager().getPackageInfo(TERMUX_PKG, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void run(String lang, String code, Listener listener) {
        if (code == null || code.trim().isEmpty()) {
            listener.onResult(false, "", "", -1, "EMPTY_CODE");
            return;
        }
        if (code.length() > MAX_CODE) {
            listener.onResult(false, "", "", -1, "CODE_TOO_LARGE");
            return;
        }
        if (!isInstalled()) {
            listener.onResult(false, "", "", -1, "NO_TERMUX");
            return;
        }
        if (act.checkSelfPermission(TERMUX_RUN_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            pendingCode = code;
            pendingLang = lang;
            pendingListener = listener;
            try {
                act.requestPermissions(new String[]{TERMUX_RUN_PERMISSION}, PERMISSION_REQUEST);
            } catch (Exception e) {
                pendingCode = null;
                pendingListener = null;
                listener.onResult(false, "", "", -1, "NO_PERMISSION");
            }
            return;
        }
        start(lang, code, listener);
    }

    public boolean onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode != PERMISSION_REQUEST) return false;
        Listener l = pendingListener;
        String lang = pendingLang;
        String code = pendingCode;
        pendingListener = null;
        pendingLang = null;
        pendingCode = null;
        if (l == null) return true;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            start(lang, code, l);
        } else {
            l.onResult(false, "", "", -1, "NO_PERMISSION");
        }
        return true;
    }

    private void start(String lang, String code, Listener listener) {
        String kind = kindFor(lang);
        if (kind == null) kind = "bash";
        String ext;
        String runCmd;
        if ("python".equals(kind)) {
            ext = "py";
            runCmd = "python main.py";
        } else if ("node".equals(kind)) {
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
            listener.onResult(false, "", "", -1, "START_FAILED: " + e.getMessage());
            return;
        }
        String script = "export PATH=/data/data/com.termux/files/usr/bin:$PATH\n"
                + "cd " + TERMUX_HOME + " || exit 1\n"
                + "mkdir -p .buffy && cd .buffy\n"
                + "echo '" + b64 + "' | base64 -d > main." + ext + "\n"
                + runCmd + "\n";
        String id = "run-" + SEQ.incrementAndGet();
        listeners.put(id, listener);
        try {
            int reqCode = SEQ.incrementAndGet();
            Intent resultIntent = new Intent(TERMUX_RESULT_ACTION);
            resultIntent.setPackage(act.getPackageName());
            resultIntent.putExtra("id", id);
            int flags = PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pending = PendingIntent.getBroadcast(act, reqCode, resultIntent, flags);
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
            act.startService(i);
        } catch (Exception e) {
            listeners.remove(id);
            listener.onResult(false, "", "", -1, "START_FAILED: " + e.getMessage());
        }
    }

    private void handleResult(Intent intent) {
        if (intent == null) return;
        String id = intent.getStringExtra("id");
        if (id == null) return;
        Listener listener = listeners.remove(id);
        if (listener == null) return;
        Bundle bundle = intent.getBundleExtra("result");
        if (bundle == null) {
            listener.onResult(false, "", "", -1, "NO_RESULT");
            return;
        }
        String stdout = bundle.getString("stdout", "");
        String stderr = bundle.getString("stderr", "");
        int exitCode = bundle.getInt("exitCode", -1);
        int err = bundle.getInt("err", -1);
        String errmsg = bundle.getString("errmsg", "");
        boolean transportOk = (errmsg == null || errmsg.isEmpty()) && (err == -1 || err == 0);
        listener.onResult(transportOk, stdout == null ? "" : stdout, stderr == null ? "" : stderr,
                exitCode, errmsg == null ? "" : errmsg);
    }
}
