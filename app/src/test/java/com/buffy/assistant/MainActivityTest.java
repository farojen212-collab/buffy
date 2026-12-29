package com.buffy.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Field;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainActivityTest {

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void setText(Object o, String name, String value) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        ((EditText) f.get(o)).setText(value);
    }

    private void waitIdle(MainActivity a) throws Exception {
        for (int i = 0; i < 400; i++) {
            ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
            Object busy = field(a, "busy");
            if (!(Boolean) busy) {
                // let pending UI posts run
                ShadowLooper.idleMainLooper();
                return;
            }
            Thread.sleep(50);
        }
    }

    @Test
    public void mainScreenSendSettingsAndBuildModeWork() throws Exception {
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctrl.get();
        assertNotNull(a);
        Store store = (Store) field(a, "store");

        // Main screen: welcome visible, sidebar hidden, title set.
        LinearLayout welcome = (LinearLayout) field(a, "welcome");
        assertEquals(View.VISIBLE, welcome.getVisibility());
        LinearLayout sidebar = (LinearLayout) field(a, "sidebar");
        assertEquals(View.GONE, sidebar.getVisibility());
        TextView title = (TextView) field(a, "titleView");
        assertNotNull(title.getText());

        // Open sidebar then close it.
        a.findViewById(android.R.id.content);
        View menuBtn = null;
        // menu button is the first chip in topbar; find by text "☰"
        View root = (View) field(a, "root");
        menuBtn = findByText(root, "☰");
        assertNotNull(menuBtn);
        menuBtn.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(View.VISIBLE, sidebar.getVisibility());

        // Send a demo message (no API key configured).
        EditText input = (EditText) field(a, "input");
        input.setText("سلام");
        View sendBtn = (View) field(a, "sendBtn");
        sendBtn.performClick();
        waitIdle(a);
        LinearLayout messagesBox = (LinearLayout) field(a, "messagesBox");
        assertTrue("user and assistant bubbles must exist", messagesBox.getChildCount() >= 2);
        assertEquals(View.GONE, welcome.getVisibility());
        assertTrue(store.chats.length() >= 1);
        JSONObject chat = store.chats.getJSONObject(0);
        assertEquals(2, chat.getJSONArray("messages").length());
        assertEquals("assistant", chat.getJSONArray("messages").getJSONObject(1).getString("role"));

        // Build mode toggle.
        View buildBtn = (View) field(a, "buildBtn");
        assertFalse(store.settings.optBoolean("buildMode", false));
        buildBtn.performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(store.settings.optBoolean("buildMode", false));
        buildBtn.performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(store.settings.optBoolean("buildMode", false));

        // Settings dialog: open, fill, save.
        View topSettings = findByText(root, "⚙");
        assertNotNull(topSettings);
        topSettings.performClick();
        ShadowLooper.idleMainLooper();
        Dialog dlg = (Dialog) field(a, "settingsDialog");
        assertNotNull(dlg);
        assertTrue(dlg.isShowing());
        setText(a, "baseUrlIn", "https://api.groq.com/openai/v1");
        setText(a, "modelIn", "llama-3.3-70b-versatile");
        setText(a, "apiKeyIn", "test-key");
        View saveBtn = findByText(dlg.getWindow().getDecorView(), "ذخیره");
        if (saveBtn == null) saveBtn = findByText(dlg.getWindow().getDecorView(), "Save");
        assertNotNull(saveBtn);
        saveBtn.performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(dlg.isShowing());
        assertEquals("https://api.groq.com/openai/v1", store.settings.optString("baseUrl"));
        assertEquals("llama-3.3-70b-versatile", store.settings.optString("model"));
        assertEquals("test-key", store.settings.optString("apiKey"));

        // Model picker opens without crashing.
        TextView modelChip = (TextView) field(a, "modelChip");
        modelChip.performClick();
        ShadowLooper.idleMainLooper();
        Dialog md = (Dialog) field(a, "modelDialog");
        assertNotNull(md);
        assertTrue(md.isShowing());
        md.dismiss();

        ctrl.pause().stop().destroy();
    }

    private static View findByText(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return root;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findByText(g.getChildAt(i), text);
                if (r != null) return r;
            }
        }
        return null;
    }

    @Test
    public void voiceResultIsInsertedIntoInput() throws Exception {
        org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication())
                .grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctrl.get();
        View mic = (View) field(a, "micBtn");
        mic.performClick();
        ShadowLooper.idleMainLooper();
        Intent data = new Intent();
        java.util.ArrayList<String> list = new java.util.ArrayList<>();
        list.add("سلام دنیا");
        data.putStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS, list);
        a.onActivityResult(1004, android.app.Activity.RESULT_OK, data);
        ShadowLooper.idleMainLooper();
        EditText input = (EditText) field(a, "input");
        assertEquals("سلام دنیا", input.getText().toString());
        ctrl.pause().stop().destroy();
    }

    private static java.net.ServerSocket startMiniServer(final String replyJson) throws Exception {
        final java.net.ServerSocket ss = new java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try (java.net.Socket s = ss.accept()) {
                    java.io.InputStream in = s.getInputStream();
                    java.io.ByteArrayOutputStream head = new java.io.ByteArrayOutputStream();
                    int c;
                    while ((c = in.read()) != -1) {
                        head.write(c);
                        byte[] b = head.toByteArray();
                        int n = b.length;
                        if (n >= 4 && b[n - 4] == '\r' && b[n - 3] == '\n' && b[n - 2] == '\r' && b[n - 1] == '\n') break;
                    }
                    byte[] out = replyJson.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    String h = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
                            + out.length + "\r\nConnection: close\r\n\r\n";
                    s.getOutputStream().write(h.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    s.getOutputStream().write(out);
                    s.getOutputStream().flush();
                } catch (Exception e) {
                    if (ss.isClosed()) break;
                }
            }
        });
        t.setDaemon(true);
        t.start();
        return ss;
    }

    @Test
    public void buildModeTestsHtmlAndFinishes() throws Exception {
        final String replyJson = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"این یک صفحه است\\n```html\\n<html><body><h1>Hi</h1></body></html>\\n```\"}}]}";
        java.net.ServerSocket server = startMiniServer(replyJson);
        try {
            int port = server.getLocalPort();
            ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
            MainActivity a = ctrl.get();
            Store store = (Store) field(a, "store");
            store.settings.put("provider", "custom");
            store.settings.put("baseUrl", "http://127.0.0.1:" + port);
            store.settings.put("model", "test-model");
            store.settings.put("apiKey", "k");
            store.settings.put("buildMode", true);
            store.saveSettings();

            ((EditText) field(a, "input")).setText("یک سایت بساز");
            ((View) field(a, "sendBtn")).performClick();
            waitIdle(a);
            LinearLayout messagesBox = (LinearLayout) field(a, "messagesBox");
            assertTrue("build reply must be shown", messagesBox.getChildCount() >= 2);
            JSONObject chat = store.chats.getJSONObject(0);
            org.json.JSONArray msgs = chat.getJSONArray("messages");
            assertTrue(msgs.length() >= 2);
            JSONObject last = msgs.getJSONObject(msgs.length() - 1);
            assertEquals("assistant", last.getString("role"));
            assertTrue(last.getString("content").contains("```html"));
            ctrl.pause().stop().destroy();
        } finally {
            try { server.close(); } catch (Exception ignored) { }
        }
    }

    @Test
    public void runnerActivityOpensWithoutCrash() {
        Intent i = new Intent(org.robolectric.RuntimeEnvironment.getApplication(), RunnerActivity.class);
        i.putExtra(RunnerActivity.EXTRA_KIND, "html");
        i.putExtra(RunnerActivity.EXTRA_CODE, "<html><body><h1>Hi</h1><script>console.log('ok')</script></body></html>");
        ActivityController<RunnerActivity> c = Robolectric.buildActivity(RunnerActivity.class, i).setup();
        assertNotNull(c.get());
        c.pause().stop().destroy();
    }
}
