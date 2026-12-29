package com.buffy.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Buffy assistant: native Android UI. */
public class MainActivity extends Activity {

    /* ---------- Palette ---------- */
    private static final int C_BG = 0xFF0B0B10;
    private static final int C_PANEL = 0xFF12121A;
    private static final int C_PANEL2 = 0xFF171722;
    private static final int C_BORDER = 0xFF262636;
    private static final int C_TEXT = 0xFFECECF5;
    private static final int C_MUTED = 0xFF8C8CA6;
    private static final int C_ACCENT = 0xFF8B7CFF;
    private static final int C_GREEN = 0xFF3DDC97;
    private static final int C_RED = 0xFFFF6B7A;
    private static final int C_RED_BG = 0xFF2A1418;
    private static final int C_RED_TEXT = 0xFFFFB3BD;
    private static final int C_CODE_BG = 0xFF0E0E16;
    private static final int C_CODE_TEXT = 0xFFD8D8FF;
    private static final int C_USER_BG = 0xFF2B2B55;

    /* ---------- Requests ---------- */
    private static final int FILE_CHOOSER_REQUEST = 1001;
    private static final int VOICE_PERMISSION_REQUEST = 1003;
    private static final int VOICE_REQUEST = 1004;

    private static final int MAX_ATTACHMENTS = 6;
    private static final int MAX_BUILD_ROUNDS = 2;

    private static final String OPENROUTER_BASE = "https://openrouter.ai/api/v1";
    private static final String POLLINATIONS_IMAGE = "https://image.pollinations.ai/prompt/";
    private static final String UPDATE_DISMISS_KEY = "buffy.update.dismissed";

    private static final String DEFAULT_IMAGE_MODEL = "bytedance-seed/seedream-4.5";
    private static final String DEFAULT_VIDEO_MODEL = "google/veo-3.1";

    private static final String BUILD_PROMPT = "BUILD MODE IS ON. When the user asks for a website, web app, game, tool or UI, build it completely instead of only explaining. Reply with ONE self-contained code block in the right language: ```html for websites, apps, games, tools and UIs (all CSS and JS inline, no external files or libraries, no placeholders, no TODOs, it must work at once); ```python for Python; ```bash for shell scripts. Keep text outside the code block to one short sentence. The app runs your code and sends you console errors or program output. When you get an AUTOMATED TEST RESULT message, fix every error and return the complete corrected code again in one code block of the same language.";

    private static final String JALALI_CODE = "function jalaliToGregorian(jy, jm, jd) {\n"
            + "  const g_d_m = [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334];\n"
            + "  let jy2 = jy > 979 ? 32 : 0;\n"
            + "  let days = 365 * jy + Math.floor(jy / 33) * 8 + Math.floor(((jy % 33) + 3) / 4) + 78 + jd +\n"
            + "    (jm < 7 ? (jm - 1) * 31 : (jm - 7) * 30 + 186);\n"
            + "  jy2 += 400;\n"
            + "  let gy = days > 79 ? 400 + Math.floor((days - 79) / 391) : 0;\n"
            + "  days = days > 79 ? days - 391 * Math.floor((days - 79) / 391) : days;\n"
            + "  let gm = days > 0 ? 1 : 12;\n"
            + "  let gd = days > 0 ? days : days + 391;\n"
            + "  return { gy, gm, gd };\n"
            + "}";

    /* ---------- Providers ---------- */
    private static final Map<String, String[]> PROVIDERS = new HashMap<>();
    static {
        PROVIDERS.put("openrouter", new String[]{"OpenRouter", "https://openrouter.ai/api/v1", "https://openrouter.ai/keys"});
        PROVIDERS.put("gemini", new String[]{"Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "https://aistudio.google.com/apikey"});
        PROVIDERS.put("groq", new String[]{"Groq", "https://api.groq.com/openai/v1", "https://console.groq.com/keys"});
        PROVIDERS.put("pollinations", new String[]{"Pollinations", "https://text.pollinations.ai/openai", ""});
        PROVIDERS.put("custom", new String[]{"Custom", "", ""});
    }
    private static final Map<String, String[]> PRESETS = new HashMap<>();
    static {
        PRESETS.put("openrouter", new String[]{"https://openrouter.ai/api/v1", "deepseek/deepseek-chat-v3.1:free"});
        PRESETS.put("gemini", new String[]{"https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"});
        PRESETS.put("groq", new String[]{"https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"});
        PRESETS.put("pollinations", new String[]{"https://text.pollinations.ai/openai", "openai"});
        PRESETS.put("custom", new String[]{"", ""});
    }
    private static final Map<String, String[][]> STATIC_MODELS = new HashMap<>();
    static {
        STATIC_MODELS.put("gemini", new String[][]{
                {"gemini-2.5-flash", "Gemini 2.5 Flash"},
                {"gemini-3-flash", "Gemini 3 Flash"},
                {"gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite"}});
        STATIC_MODELS.put("groq", new String[][]{
                {"llama-3.3-70b-versatile", "Llama 3.3 70B"},
                {"openai/gpt-oss-120b", "GPT-OSS 120B"},
                {"qwen/qwen3-32b", "Qwen3 32B"},
                {"moonshotai/kimi-k2-instruct", "Kimi K2"}});
        STATIC_MODELS.put("pollinations", new String[][]{
                {"openai", "OpenAI (Pollinations)"},
                {"openai-fast", "OpenAI Fast"},
                {"qwen-coder", "Qwen Coder"}});
    }
    private static final String[][] FALLBACK_FREE = {
            {"deepseek/deepseek-chat-v3.1:free", "DeepSeek Chat (free)"},
            {"qwen/qwen3-coder:free", "Qwen3 Coder (free)"},
            {"moonshotai/kimi-k2:free", "Kimi K2 (free)"},
            {"openai/gpt-oss-20b:free", "GPT-OSS 20B (free)"},
            {"meta-llama/llama-3.3-70b-instruct:free", "Llama 3.3 70B (free)"},
            {"z-ai/glm-4.5-air:free", "GLM 4.5 Air (free)"},
            {"mistralai/mistral-small-3.2-24b-instruct:free", "Mistral Small (free)"}};

    /* ---------- State ---------- */
    private Store store;
    private String currentLang = "en";
    private String activeId;
    private boolean busy;
    private final ExecutorService pool = Executors.newCachedThreadPool();

    private final List<MediaItem> pendingMedia = new ArrayList<>();
    private UpdateManager.Release latestUpdate;
    private String updateCheckLabelState = "";
    private TextView checkUpdateBtn;
    private TermuxRunner termuxRunner;
    private boolean welcomed;

    private WebView softKeyboardDummy;
    private FrameLayout root;
    private LinearLayout mainArea;
    private LinearLayout updateBar;
    private TextView updateText;
    private TextView updateSub;
    private TextView updateNowBtn;
    private TextView updateLaterBtn;
    private TextView titleView;
    private TextView modelChip;
    private ScrollView chatScroll;
    private LinearLayout chatBox;
    private LinearLayout welcome;
    private LinearLayout messagesBox;
    private LinearLayout attachNote;
    private TextView attachNoteText;
    private ScrollView attachmentsScroll;
    private LinearLayout attachmentsRow;
    private EditText input;
    private TextView micBtn;
    private TextView buildBtn;
    private TextView sendBtn;
    private TextView hintView;
    private View scrim;
    private LinearLayout sidebar;
    private LinearLayout chatListBox;
    private TextView connStatusText;
    private View connDot;
    private TextView sidebarNewBtn;
    private TextView sidebarChatsLabel;
    private TextView sidebarSettingsBtn;
    private TextView sidebarBrandName;
    private TextView sidebarBrandTag;

    /* ---------- Settings form fields ---------- */
    private Dialog settingsDialog;
    private String formProvider = "custom";
    private Spinner presetSpin;
    private Spinner languageSpin;
    private Spinner imageServiceSpin;
    private EditText baseUrlIn;
    private EditText modelIn;
    private EditText apiKeyIn;
    private EditText systemPromptIn;
    private EditText imageModelIn;
    private EditText videoModelIn;
    private EditText openRouterKeyIn;
    private TextView keyHelpView;
    private final String[] langValues = {"system", "fa", "en", "ar", "fr", "de", "ru", "he"};
    private static final String[] PRESET_VALUES = {"", "openrouter", "gemini", "groq", "pollinations", "custom"};
    private static final String[] IMAGE_SVC_VALUES = {"pollinations", "openrouter", "off"};

    /* ---------- Model sheet ---------- */
    private Dialog modelDialog;
    private LinearLayout modelListBox;
    private final List<String[]> freeModels = new ArrayList<>();
    private boolean freeModelsLoading;

    /* ---------- Voice / TTS ---------- */
    private boolean voicePending;
    private TextToSpeech tts;
    private boolean ttsReady;
    private String pendingSpeak;
    private String pendingSpeakLang;
    private String voiceLang = "";
    private TextView speakingBtn;
    private boolean speaking;

    /* ---------- Build test bridge ---------- */
    private static class TestBridge {
        final List<String> errors;
        TestBridge(List<String> errors) { this.errors = errors; }
        @JavascriptInterface
        public void log(String kind, String text) {
            if ("error".equals(kind) && errors.size() < 12) {
                String s = text == null ? "" : text;
                if (s.length() > 500) s = s.substring(0, 500);
                errors.add(s);
            }
        }
    }

    private String t(String key, Object... kv) {
        return I18n.t(currentLang, key, kv);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /* =====================================================================
     *  Lifecycle
     * ===================================================================== */

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        currentLang = I18n.resolve(store.settings.optString("language", "system"), I18n.systemLang());
        if (store.chats.length() > 0) {
            JSONObject first = store.chats.optJSONObject(0);
            activeId = first == null ? null : first.optString("id", null);
        }
        termuxRunner = new TermuxRunner(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(C_BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        mainArea = new LinearLayout(this);
        mainArea.setOrientation(LinearLayout.VERTICAL);
        mainArea.setBackgroundColor(C_BG);
        root.addView(mainArea, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        buildMainArea();
        buildScrimAndSidebar();
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }

        applyLanguage();
        renderMessages();
        updateBar.postDelayed(() -> checkForUpdate(false), 700);
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
            tts = null;
            ttsReady = false;
        }
        if (termuxRunner != null) termuxRunner.destroy();
        pool.shutdownNow();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (sidebar.getVisibility() == View.VISIBLE) closeSidebar();
        else finish();
    }

    /* =====================================================================
     *  View helpers
     * ===================================================================== */

    private GradientDrawable round(int fill, float radiusDp, int strokeColor, boolean stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp((int) radiusDp));
        if (stroke) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private GradientDrawable round(int fill, float radiusDp) {
        return round(fill, radiusDp, 0, false);
    }

    private TextView textView(CharSequence text, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView chipBtn(String text, int textColor, int bg, int stroke, float sizeSp) {
        TextView b = textView(text, sizeSp, textColor, false);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setBackground(round(bg, 12, stroke, true));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    private LinearLayout.LayoutParams lpM(int w, int h, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private boolean isRtl() {
        return I18n.isRtl(currentLang);
    }

    /* =====================================================================
     *  Main layout
     * ===================================================================== */

    private void buildMainArea() {
        // Update bar
        updateBar = new LinearLayout(this);
        updateBar.setOrientation(LinearLayout.HORIZONTAL);
        updateBar.setGravity(Gravity.CENTER_VERTICAL);
        updateBar.setBackgroundColor(0xFF1B1830);
        updateBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        updateBar.setVisibility(View.GONE);
        LinearLayout updateMsg = new LinearLayout(this);
        updateMsg.setOrientation(LinearLayout.VERTICAL);
        updateText = textView("", 13, C_TEXT, true);
        updateSub = textView("", 11, C_MUTED, false);
        updateSub.setSingleLine(true);
        updateSub.setEllipsize(TextUtils.TruncateAt.END);
        updateMsg.addView(updateText);
        updateMsg.addView(updateSub);
        updateBar.addView(updateMsg, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        updateNowBtn = chipBtn("", Color.WHITE, C_ACCENT, C_ACCENT, 12);
        updateBar.addView(updateNowBtn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0, 0));
        updateLaterBtn = chipBtn("", C_TEXT, C_PANEL2, C_BORDER, 12);
        updateBar.addView(updateLaterBtn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0, 0));
        mainArea.addView(updateBar);
        updateNowBtn.setOnClickListener(v -> startUpdateDownload());
        updateLaterBtn.setOnClickListener(v -> {
            if (latestUpdate != null) {
                getSharedPreferences("buffy_native", MODE_PRIVATE).edit()
                        .putString(UPDATE_DISMISS_KEY, latestUpdate.version).apply();
            }
            updateBar.setVisibility(View.GONE);
        });

        // Top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(C_BG);
        topBar.setPadding(dp(8), dp(8), dp(8), dp(8));
        TextView menuBtn = chipBtn("☰", C_TEXT, Color.TRANSPARENT, 0, 18);
        menuBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        topBar.addView(menuBtn);
        menuBtn.setOnClickListener(v -> openSidebar());

        titleView = textView("", 16, C_TEXT, true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setPadding(dp(8), 0, dp(8), 0);
        topBar.addView(titleView, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        modelChip = chipBtn("", C_ACCENT, 0xFF1A1830, 0xFF2E2A58, 12);
        modelChip.setSingleLine(true);
        modelChip.setMaxWidth(dp(150));
        modelChip.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(modelChip);
        modelChip.setOnClickListener(v -> openModelSheet());

        TextView topSettingsBtn = chipBtn("⚙", C_TEXT, Color.TRANSPARENT, 0, 18);
        topSettingsBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        topBar.addView(topSettingsBtn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0, 0));
        topSettingsBtn.setOnClickListener(v -> openSettings(null, null));
        mainArea.addView(topBar);

        // Chat area
        chatScroll = new ScrollView(this);
        chatScroll.setBackgroundColor(C_BG);
        chatScroll.setFillViewport(true);
        chatBox = new LinearLayout(this);
        chatBox.setOrientation(LinearLayout.VERTICAL);
        chatBox.setPadding(dp(12), dp(8), dp(12), dp(12));

        welcome = buildWelcome();
        chatBox.addView(welcome);

        messagesBox = new LinearLayout(this);
        messagesBox.setOrientation(LinearLayout.VERTICAL);
        chatBox.addView(messagesBox);

        chatScroll.addView(chatBox, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mainArea.addView(chatScroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Composer
        LinearLayout composerWrap = new LinearLayout(this);
        composerWrap.setOrientation(LinearLayout.VERTICAL);
        composerWrap.setBackgroundColor(C_PANEL);
        composerWrap.setPadding(dp(8), dp(6), dp(8), dp(6));

        attachNote = new LinearLayout(this);
        attachNote.setOrientation(LinearLayout.HORIZONTAL);
        attachNote.setVisibility(View.GONE);
        attachNoteText = textView("", 12, C_MUTED, false);
        attachNote.addView(attachNoteText, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        composerWrap.addView(attachNote);

        attachmentsScroll = new ScrollView(this);
        attachmentsScroll.setHorizontalScrollBarEnabled(false);
        attachmentsScroll.setVisibility(View.GONE);
        attachmentsRow = new LinearLayout(this);
        attachmentsRow.setOrientation(LinearLayout.HORIZONTAL);
        attachmentsRow.setPadding(0, dp(4), 0, dp(4));
        attachmentsScroll.addView(attachmentsRow, new ScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        composerWrap.addView(attachmentsScroll);

        LinearLayout composerRow = new LinearLayout(this);
        composerRow.setOrientation(LinearLayout.HORIZONTAL);
        composerRow.setGravity(Gravity.BOTTOM);

        TextView attachBtn = chipBtn("＋", C_TEXT, C_PANEL2, C_BORDER, 18);
        attachBtn.setContentDescription(t("attach"));
        composerRow.addView(attachBtn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 4, 0));
        attachBtn.setOnClickListener(v -> pickMedia());

        input = new EditText(this);
        input.setHint(t("inputPlaceholder"));
        input.setHintTextColor(C_MUTED);
        input.setTextColor(C_TEXT);
        input.setTextSize(15);
        input.setBackground(round(C_PANEL2, 18, C_BORDER, true));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMaxLines(5);
        input.setMinHeight(dp(44));
        input.setLayoutParams(lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        composerRow.addView(input);

        micBtn = chipBtn("🎤", C_TEXT, C_PANEL2, C_BORDER, 16);
        micBtn.setContentDescription(t("voiceStart"));
        composerRow.addView(micBtn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 4, 0));
        micBtn.setOnClickListener(v -> startVoice());

        buildBtn = chipBtn("</>", C_TEXT, C_PANEL2, C_BORDER, 12);
        buildBtn.setContentDescription(t("buildMode"));
        composerRow.addView(buildBtn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 4, 0));
        buildBtn.setOnClickListener(v -> toggleBuildMode());

        sendBtn = chipBtn("↑", Color.WHITE, C_ACCENT, C_ACCENT, 18);
        sendBtn.setContentDescription(t("send"));
        sendBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        composerRow.addView(sendBtn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0, 0));
        sendBtn.setOnClickListener(v -> sendMessage(input.getText().toString()));

        composerWrap.addView(composerRow);

        hintView = textView(t("hint"), 11, C_MUTED, false);
        hintView.setGravity(Gravity.CENTER);
        hintView.setPadding(0, dp(4), 0, 0);
        composerWrap.addView(hintView);

        mainArea.addView(composerWrap);
    }

    private LinearLayout buildWelcome() {
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setGravity(Gravity.CENTER_HORIZONTAL);
        w.setPadding(dp(8), dp(28), dp(8), dp(10));

        TextView orb = textView("B", 28, Color.WHITE, true);
        orb.setGravity(Gravity.CENTER);
        GradientDrawable orbBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{C_ACCENT, 0xFF4F8DFF});
        orbBg.setShape(GradientDrawable.OVAL);
        orb.setBackground(orbBg);
        w.addView(orb, new LinearLayout.LayoutParams(dp(64), dp(64)));

        TextView title = textView("", 24, C_TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(14), 0, 0);
        title.setTag("welcomeTitle");
        w.addView(title);

        TextView sub = textView("", 14, C_MUTED, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(dp(12), dp(6), dp(12), dp(14));
        sub.setLineSpacing(dp(3), 1f);
        sub.setTag("welcomeSub");
        w.addView(sub);

        LinearLayout sugg = new LinearLayout(this);
        sugg.setOrientation(LinearLayout.VERTICAL);
        String[][] items = {
                {"⌘", t("s1t"), t("s1s"), t("s1p")},
                {"!", t("s2t"), t("s2s"), t("s2p")},
                {"✎", t("s3t"), t("s3s"), t("s3p")},
                {"✦", t("s4t"), t("s4s"), t("s4p")}};
        for (String[] it : items) {
            final String prompt = it[3];
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(round(C_PANEL, 16, C_BORDER, true));
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            card.setClickable(true);
            TextView ico = textView(it[0], 16, C_ACCENT, true);
            ico.setGravity(Gravity.CENTER);
            ico.setBackground(round(0xFF1A1830, 10));
            card.addView(ico, new LinearLayout.LayoutParams(dp(36), dp(36)));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(10), 0, 0, 0);
            col.addView(textView(it[1], 14, C_TEXT, true));
            TextView st = textView(it[2], 12, C_MUTED, false);
            st.setTag("suggSub");
            col.addView(st);
            card.addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.setOnClickListener(v -> sendMessage(prompt));
            card.setTag(new String[]{it[1], it[2]});
            sugg.addView(card, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 8));
        }
        w.addView(sugg, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0));
        w.setTag(sugg);
        return w;
    }

    private void buildScrimAndSidebar() {
        scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v -> closeSidebar());
        root.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int sidebarW = Math.min(dp(300), (int) (screenW * 0.84));
        sidebar = new LinearLayout(this);
        sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setBackgroundColor(0xFF0E0E15);
        sidebar.setPadding(dp(14), dp(14), dp(14), dp(14));
        sidebar.setVisibility(View.GONE);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(sidebarW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START);
        root.addView(sidebar, slp);

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = textView("B", 18, Color.WHITE, true);
        mark.setGravity(Gravity.CENTER);
        GradientDrawable mbg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{C_ACCENT, 0xFF4F8DFF});
        mbg.setCornerRadius(dp(12));
        mark.setBackground(mbg);
        brand.addView(mark, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout bt = new LinearLayout(this);
        bt.setOrientation(LinearLayout.VERTICAL);
        bt.setPadding(dp(10), 0, 0, 0);
        sidebarBrandName = textView("", 16, C_TEXT, true);
        sidebarBrandTag = textView("", 12, C_MUTED, false);
        bt.addView(sidebarBrandName);
        bt.addView(sidebarBrandTag);
        brand.addView(bt, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sidebar.addView(brand);

        sidebarNewBtn = textView("", 14, Color.WHITE, true);
        sidebarNewBtn.setGravity(Gravity.CENTER);
        sidebarNewBtn.setPadding(dp(10), dp(11), dp(10), dp(11));
        GradientDrawable nbg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{C_ACCENT, 0xFF4F8DFF});
        nbg.setCornerRadius(dp(14));
        sidebarNewBtn.setBackground(nbg);
        sidebarNewBtn.setClickable(true);
        sidebarNewBtn.setOnClickListener(v -> startNewChat());
        sidebar.addView(sidebarNewBtn, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 14, 0, 12));

        sidebarChatsLabel = textView("", 12, C_MUTED, false);
        sidebarChatsLabel.setPadding(dp(4), 0, dp(4), dp(6));
        sidebar.addView(sidebarChatsLabel);

        ScrollView listScroll = new ScrollView(this);
        chatListBox = new LinearLayout(this);
        chatListBox.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(chatListBox, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sidebar.addView(listScroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        sidebarSettingsBtn = textView("", 14, C_TEXT, false);
        sidebarSettingsBtn.setGravity(Gravity.CENTER);
        sidebarSettingsBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
        sidebarSettingsBtn.setBackground(round(C_PANEL2, 12, C_BORDER, true));
        sidebarSettingsBtn.setClickable(true);
        sidebarSettingsBtn.setOnClickListener(v -> openSettings(null, null));
        sidebar.addView(sidebarSettingsBtn, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 12, 0, 10));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(4), 0, dp(4), 0);
        connDot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(C_MUTED);
        connDot.setBackground(dotBg);
        statusRow.addView(connDot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        connStatusText = textView("", 12, C_MUTED, false);
        connStatusText.setPadding(dp(8), 0, 0, 0);
        statusRow.addView(connStatusText);
        sidebar.addView(statusRow);
    }

    private void openSidebar() {
        sidebar.setVisibility(View.VISIBLE);
        scrim.setVisibility(View.VISIBLE);
        int w = sidebar.getWidth();
        boolean rtl = isRtl();
        sidebar.setTranslationX(rtl ? w : -w);
        sidebar.animate().translationX(0).setDuration(180).start();
    }

    private void closeSidebar() {
        int w = sidebar.getWidth();
        boolean rtl = isRtl();
        sidebar.animate().translationX(rtl ? w : -w).setDuration(160)
                .withEndAction(() -> {
                    sidebar.setVisibility(View.GONE);
                    scrim.setVisibility(View.GONE);
                }).start();
    }

    /* =====================================================================
     *  Language
     * ===================================================================== */

    private void applyLanguage() {
        currentLang = I18n.resolve(store.settings.optString("language", "system"), I18n.systemLang());
        root.setLayoutDirection(isRtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        sidebarBrandName.setText(t("brandName"));
        sidebarBrandTag.setText(t("brandTag"));
        sidebarNewBtn.setText("＋  " + t("newChat"));
        sidebarChatsLabel.setText(t("chats"));
        sidebarSettingsBtn.setText("⚙  " + t("settingsConn"));
        input.setHint(t("inputPlaceholder"));
        micBtn.setContentDescription(t("voiceStart"));
        buildBtn.setContentDescription(t("buildMode"));
        sendBtn.setContentDescription(t("send"));
        if (welcome != null) {
            TextView wt = welcome.findViewWithTag("welcomeTitle");
            if (wt != null) {
                String s = t("welcomeTitle", "name", t("brandName"));
                SpannableStringBuilder sb = new SpannableStringBuilder(s);
                int idx = s.indexOf(t("brandName"));
                if (idx >= 0) {
                    sb.setSpan(new ForegroundColorSpan(C_ACCENT), idx, idx + t("brandName").length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new StyleSpan(Typeface.BOLD), idx, idx + t("brandName").length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                wt.setText(sb);
            }
            TextView ws = welcome.findViewWithTag("welcomeSub");
            if (ws != null) ws.setText(t("welcomeSub"));
            String[][] d = {{"s1t", "s1s"}, {"s2t", "s2s"}, {"s3t", "s3s"}, {"s4t", "s4s"}};
            LinearLayout sugg = (LinearLayout) welcome.getTag();
            if (sugg != null) {
                for (int i = 0; i < sugg.getChildCount() && i < d.length; i++) {
                    LinearLayout card = (LinearLayout) sugg.getChildAt(i);
                    LinearLayout col = (LinearLayout) card.getChildAt(1);
                    ((TextView) col.getChildAt(0)).setText(t(d[i][0]));
                    TextView st = (TextView) col.getChildAt(1);
                    st.setText(t(d[i][1]));
                    final String promptKey = "s" + (i + 1) + "p";
                    card.setOnClickListener(v -> sendMessage(t(promptKey)));
                }
            }
        }
        if (hintView != null) hintView.setText(t("hint"));
        if (updateBar.getVisibility() == View.VISIBLE) {
            updateLaterBtn.setText(t("updateLater"));
            if (latestUpdate != null) updateText.setText(t("updateAvailable", "v", latestUpdate.version));
            if (!"".equals(updateCheckLabelState)) {
                updateNowBtn.setText(t("updateNow"));
            } else {
                updateNowBtn.setText(t("updateNow"));
            }
        } else {
            updateNowBtn.setText(t("updateNow"));
            updateLaterBtn.setText(t("updateLater"));
        }
        renderHeader();
        renderChatList();
        renderBuildBtn();
    }

    /* =====================================================================
     *  Chat list & header
     * ===================================================================== */

    private JSONObject activeChat() {
        if (activeId == null) return null;
        for (int i = 0; i < store.chats.length(); i++) {
            JSONObject c = store.chats.optJSONObject(i);
            if (c != null && activeId.equals(c.optString("id", ""))) return c;
        }
        return null;
    }

    private JSONObject ensureChat() {
        JSONObject chat = activeChat();
        if (chat != null) return chat;
        chat = new JSONObject();
        try {
            chat.put("id", uid());
            chat.put("title", t("newChatTitle"));
            chat.put("messages", new JSONArray());
            chat.put("createdAt", System.currentTimeMillis());
            store.chats = prepend(store.chats, chat);
            activeId = chat.optString("id");
            store.saveChats();
            renderChatList();
        } catch (Exception ignored) { }
        return chat;
    }

    private JSONArray prepend(JSONArray arr, JSONObject item) {
        JSONArray out = new JSONArray();
        out.put(item);
        for (int i = 0; i < arr.length(); i++) out.put(arr.opt(i));
        return out;
    }

    private static String uid() {
        return Long.toString(System.currentTimeMillis(), 36) + Integer.toHexString((int) (Math.random() * 1e6));
    }

    private void renderChatList() {
        if (chatListBox == null) return;
        chatListBox.removeAllViews();
        if (store.chats.length() == 0) {
            TextView empty = textView(t("emptyChats"), 13, C_MUTED, false);
            empty.setPadding(dp(6), dp(8), dp(6), dp(8));
            chatListBox.addView(empty);
            return;
        }
        for (int i = 0; i < store.chats.length(); i++) {
            final JSONObject chat = store.chats.optJSONObject(i);
            if (chat == null) continue;
            final String id = chat.optString("id", "");
            boolean active = id.equals(activeId);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(round(active ? 0xFF1E1C3A : Color.TRANSPARENT, 12, C_BORDER, active));
            row.setPadding(dp(10), dp(9), dp(6), dp(9));
            row.setClickable(true);
            TextView title = textView(chat.optString("title", t("newChatTitle")), 13, active ? C_TEXT : 0xFFC8C8DC, active);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(title, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView del = textView("✕", 12, C_MUTED, false);
            del.setPadding(dp(8), dp(2), dp(6), dp(2));
            del.setClickable(true);
            del.setContentDescription(t("deleteChat"));
            del.setOnClickListener(v -> deleteChat(id));
            row.addView(del);
            row.setOnClickListener(v -> {
                openChat(id);
                closeSidebar();
            });
            chatListBox.addView(row, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 4, 0));
        }
    }

    private void renderHeader() {
        JSONObject chat = activeChat();
        if (titleView != null) {
            titleView.setText(chat != null ? chat.optString("title", t("newChatTitle")) : t("newChatTitle"));
        }
        boolean configured = isConfigured();
        String model = store.settings.optString("model", "");
        if (modelChip != null) {
            String label = configured ? (model.length() > 26 ? model.substring(0, 25) + "…" : model) : t("demoMode");
            if (label.isEmpty()) label = configured ? t("connected") : t("demoMode");
            modelChip.setText(label);
        }
        if (connStatusText != null) {
            connStatusText.setText(configured ? t("connected") : t("demoMode"));
            connStatusText.setTextColor(configured ? C_GREEN : C_MUTED);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(configured ? C_GREEN : C_MUTED);
            connDot.setBackground(dotBg);
        }
        renderBuildBtn();
    }

    private void openChat(String id) {
        activeId = id;
        renderChatList();
        renderHeader();
        renderMessages();
    }

    private void deleteChat(String id) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < store.chats.length(); i++) {
            JSONObject c = store.chats.optJSONObject(i);
            if (c != null && !id.equals(c.optString("id", ""))) out.put(c);
        }
        store.chats = out;
        if (id.equals(activeId)) {
            JSONObject first = store.chats.optJSONObject(0);
            activeId = first == null ? null : first.optString("id", null);
        }
        store.saveChats();
        renderChatList();
        renderHeader();
        renderMessages();
    }

    private void startNewChat() {
        JSONObject current = activeChat();
        if (current != null && current.optJSONArray("messages") != null && current.optJSONArray("messages").length() == 0) {
            closeSidebar();
            input.requestFocus();
            return;
        }
        JSONObject chat = new JSONObject();
        try {
            chat.put("id", uid());
            chat.put("title", t("newChatTitle"));
            chat.put("messages", new JSONArray());
            chat.put("createdAt", System.currentTimeMillis());
        } catch (Exception ignored) { }
        store.chats = prepend(store.chats, chat);
        activeId = chat.optString("id");
        store.saveChats();
        renderChatList();
        renderHeader();
        renderMessages();
        closeSidebar();
        input.requestFocus();
    }

    private void setBusy(boolean b) {
        busy = b;
        sendBtn.setEnabled(!b);
        sendBtn.setAlpha(b ? 0.4f : 1f);
        input.setEnabled(!b);
    }

    /* =====================================================================
     *  Message rendering
     * ===================================================================== */

    private static class Bubble {
        LinearLayout row;
        LinearLayout bubble;
    }

    private void renderMessages() {
        if (messagesBox == null) return;
        messagesBox.removeAllViews();
        JSONObject chat = activeChat();
        JSONArray list = chat == null ? null : chat.optJSONArray("messages");
        List<JSONObject> visible = new ArrayList<>();
        if (list != null) {
            for (int i = 0; i < list.length(); i++) {
                JSONObject m = list.optJSONObject(i);
                if (m != null && !m.optBoolean("auto", false)) visible.add(m);
            }
        }
        boolean has = !visible.isEmpty();
        welcome.setVisibility(has ? View.GONE : View.VISIBLE);
        if (!has) return;
        for (JSONObject m : visible) {
            String role = m.optString("role", "assistant");
            if ("user".equals(role)) {
                Bubble b = makeUserBubble(m.optString("content", ""),
                        strList(m.optJSONArray("images")), strList(m.optJSONArray("frames")));
                messagesBox.addView(b.row, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 10));
            } else {
                boolean err = m.optBoolean("error", false);
                Bubble b = makeAssistantBubble();
                fillAssistantBubble(b.bubble, m.optString("content", ""), m.optJSONObject("generated"), null, err, null, false);
                messagesBox.addView(b.row, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 12));
            }
        }
        scrollToBottom();
    }

    private static List<String> strList(JSONArray arr) {
        List<String> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, null);
            if (s != null && !s.isEmpty()) out.add(s);
        }
        return out;
    }

    private Bubble makeAssistantBubble() {
        Bubble b = new Bubble();
        b.row = new LinearLayout(this);
        b.row.setOrientation(LinearLayout.HORIZONTAL);
        b.row.setGravity(Gravity.TOP);
        TextView avatar = textView("B", 12, C_ACCENT, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(round(0xFF1A1830, 14, 0xFF2E2A58, true));
        b.row.addView(avatar, new LinearLayout.LayoutParams(dp(28), dp(28)));
        b.bubble = new LinearLayout(this);
        b.bubble.setOrientation(LinearLayout.VERTICAL);
        b.bubble.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.bubble.setBackground(round(C_PANEL, 16, C_BORDER, true));
        LinearLayout.LayoutParams blp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.setMargins(dp(8), 0, 0, 0);
        b.row.addView(b.bubble, blp);
        return b;
    }

    private Bubble makeUserBubble(String text, List<String> images, List<String> frames) {
        Bubble b = new Bubble();
        b.row = new LinearLayout(this);
        b.row.setOrientation(LinearLayout.HORIZONTAL);
        b.row.setGravity(Gravity.END);
        b.bubble = new LinearLayout(this);
        b.bubble.setOrientation(LinearLayout.VERTICAL);
        b.bubble.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.bubble.setBackground(round(C_USER_BG, 16));
        List<String> media = new ArrayList<>();
        media.addAll(images);
        media.addAll(frames);
        if (!media.isEmpty()) {
            LinearLayout imgs = new LinearLayout(this);
            imgs.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < media.size() && i < MAX_ATTACHMENTS; i++) {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(round(C_PANEL2, 10));
                iv.setClipToOutline(true);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(72), dp(72));
                ilp.setMargins(0, 0, dp(6), dp(6));
                imgs.addView(iv, ilp);
                loadImageInto(iv, media.get(i));
            }
            b.bubble.addView(imgs);
        }
        if (text != null && !text.isEmpty()) {
            TextView tv = textView(text, 15, C_TEXT, false);
            tv.setLineSpacing(dp(3), 1f);
            tv.setTextIsSelectable(true);
            b.bubble.addView(tv);
        }
        int maxW = (int) (getResources().getDisplayMetrics().widthPixels * 0.82);
        ViewGroup.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        b.bubble.setLayoutParams(blp);
        b.bubble.setTag(maxW);
        b.row.addView(b.bubble);
        return b;
    }

    private Runnable onBubbleLayout = null;

    private void fillAssistantBubble(LinearLayout bubble, String raw, JSONObject generated, BuildResult built,
                                     boolean error, String statusText, boolean statusErr) {
        bubble.removeAllViews();
        int maxW = (int) (getResources().getDisplayMetrics().widthPixels * 0.84) - dp(60);
        bubble.setBackground(error ? round(C_RED_BG, 16, 0xFF5A2630, true) : round(C_PANEL, 16, C_BORDER, true));
        String text = raw == null ? "" : raw;
        if (text.isEmpty() && !error && generated == null && built == null && statusText == null) {
            TextView typing = textView("•••", 18, C_MUTED, true);
            bubble.addView(typing);
            return;
        }
        List<Markdown.Block> blocks = Markdown.parse(text, C_TEXT, C_CODE_TEXT, C_CODE_BG, C_ACCENT);
        for (Markdown.Block b : blocks) {
            if (b.isCode) {
                bubble.addView(makeCodeBlock(b, maxW));
            } else {
                TextView tv = textView(b.text, 15, error ? C_RED_TEXT : C_TEXT, false);
                tv.setLineSpacing(dp(3), 1f);
                tv.setMovementMethod(LinkMovementMethod.getInstance());
                tv.setLinkTextColor(C_ACCENT);
                tv.setMaxWidth(maxW);
                tv.setPadding(0, dp(2), 0, dp(2));
                bubble.addView(tv);
            }
        }
        if (generated != null) addGeneratedTo(bubble, generated, maxW);
        if (statusText != null) {
            TextView st = textView(statusText, 12, statusErr ? C_RED : C_MUTED, false);
            st.setPadding(0, dp(6), 0, 0);
            bubble.addView(st);
        }
        if (built != null) {
            boolean failed = !built.errors.isEmpty();
            String status = !built.ran ? t("buildNoTest")
                    : failed ? t("buildErrors", "n", built.errors.size()) : t("buildOk");
            TextView st = textView(status, 12, failed && built.ran ? C_RED : built.ran ? C_GREEN : C_MUTED, false);
            st.setPadding(0, dp(6), 0, dp(4));
            bubble.addView(st);
            TextView open = chipBtn("▶ " + ("html".equals(built.kind) ? t("openPreview") : t("runInTermux")),
                    C_TEXT, C_PANEL2, C_BORDER, 12);
            open.setOnClickListener(v -> {
                if ("html".equals(built.kind)) openRunner("html", "html", built.code);
                else openRunner("termux", built.kind, built.code);
            });
            bubble.addView(open, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 6, 0, 0));
        }
        if (!error && !text.isEmpty()) addAssistantActions(bubble, text);
    }

    private void addAssistantActions(LinearLayout bubble, final String raw) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, 0);
        final TextView copy = textView("⧉ " + t("copy"), 12, C_MUTED, false);
        copy.setPadding(dp(6), dp(4), dp(10), dp(4));
        copy.setBackground(round(C_PANEL2, 8));
        copy.setClickable(true);
        copy.setOnClickListener(v -> {
            copyToClipboard(raw);
            copy.setText("✓ " + t("copied"));
            copy.postDelayed(() -> copy.setText("⧉ " + t("copy")), 1400);
        });
        row.addView(copy, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        final TextView speak = textView("🔊 " + t("speak"), 12, C_MUTED, false);
        speak.setPadding(dp(8), dp(4), dp(8), dp(4));
        speak.setBackground(round(C_PANEL2, 8));
        speak.setClickable(true);
        speak.setOnClickListener(v -> toggleSpeak(speak, raw));
        row.addView(speak, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0, 0));
        bubble.addView(row);
    }

    private LinearLayout makeCodeBlock(Markdown.Block b, int maxW) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(C_CODE_BG, 12, C_BORDER, true));
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.setMargins(0, dp(6), 0, dp(6));
        box.setLayoutParams(boxLp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(6), dp(4));
        TextView langTv = textView(b.lang.isEmpty() ? "code" : b.lang, 11, C_MUTED, false);
        head.addView(langTv, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String runKind = runKindFor(b.lang);
        String termuxKind = runKind == null ? buildTermuxKind(b.lang) : null;
        if (runKind != null) {
            TextView run = chipBtn("▶ " + t("runCode"), C_ACCENT, C_PANEL2, C_BORDER, 11);
            run.setOnClickListener(v -> openRunner(runKind, b.lang, b.code));
            head.addView(run, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0, 0));
        }
        if (termuxKind != null) {
            TextView run = chipBtn("▶ " + t("runInTermux"), C_ACCENT, C_PANEL2, C_BORDER, 11);
            run.setOnClickListener(v -> openRunner("termux", termuxKind, b.code));
            head.addView(run, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0, 0));
        }
        final TextView copy = chipBtn(t("copy"), C_MUTED, C_PANEL2, C_BORDER, 11);
        copy.setOnClickListener(v -> {
            copyToClipboard(b.code);
            copy.setText(t("copied"));
            copy.postDelayed(() -> copy.setText(t("copy")), 1400);
        });
        head.addView(copy, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0, 0));
        box.addView(head);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(true);
        TextView code = textView(b.code, 12.5f, C_CODE_TEXT, false);
        code.setTypeface(Typeface.MONOSPACE);
        code.setPadding(dp(10), dp(4), dp(10), dp(10));
        code.setTextIsSelectable(true);
        hsv.addView(code);
        int codeW = Math.max(dp(120), maxW - dp(24));
        box.addView(hsv, new LinearLayout.LayoutParams(codeW, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private void addGeneratedTo(LinearLayout bubble, JSONObject gen, int maxW) {
        String kind = gen.optString("kind", "");
        String url = gen.optString("url", "");
        if ("image".equals(kind) && !url.isEmpty()) {
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(round(C_PANEL2, 12));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(maxW, dp(220));
            ilp.setMargins(0, dp(8), 0, dp(4));
            iv.setLayoutParams(ilp);
            bubble.addView(iv);
            loadImageInto(iv, url);
            TextView open = textView(t("openInBrowser"), 12, C_ACCENT, false);
            open.setPadding(0, dp(4), 0, 0);
            open.setClickable(true);
            open.setOnClickListener(v -> openUrl(url));
            bubble.addView(open);
        } else if ("video".equals(kind) && !url.isEmpty()) {
            TextView open = textView("▶ " + t("openInBrowser"), 13, C_ACCENT, false);
            open.setPadding(0, dp(8), 0, dp(4));
            open.setClickable(true);
            open.setOnClickListener(v -> openUrl(url));
            bubble.addView(open);
        }
    }

    private void loadImageInto(final ImageView iv, final String url) {
        if (url == null || url.isEmpty()) return;
        pool.execute(() -> {
            final Bitmap bmp = MediaUtil.decodeDataUrl(url);
            if (bmp != null) runOnUiThread(() -> {
                iv.setImageBitmap(bmp);
                iv.setVisibility(View.VISIBLE);
            });
        });
    }

    private void copyToClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Buffy", text));
        } catch (Exception ignored) { }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) { }
    }

    private void scrollToBottom() {
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void setNote(String text) {
        if (text == null || text.isEmpty()) {
            attachNote.setVisibility(View.GONE);
            attachNoteText.setText("");
        } else {
            attachNote.setVisibility(View.VISIBLE);
            attachNoteText.setText(text);
        }
    }

    /* =====================================================================
     *  Media attachments
     * ===================================================================== */

    private static class MediaItem {
        String kind;
        String preview;
        List<String> frames = new ArrayList<>();
        boolean loading;
    }

    private void pickMedia() {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(Intent.createChooser(intent, t("attach")), FILE_CHOOSER_REQUEST);
        } catch (Exception e) {
            setNote(t("mediaError"));
        }
    }

    private void handlePickedMedia(Intent data) {
        if (data == null) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        if (pendingMedia.size() + uris.size() > MAX_ATTACHMENTS) {
            setNote(t("mediaTooMany", "n", MAX_ATTACHMENTS));
        }
        for (final Uri uri : uris) {
            if (pendingMedia.size() >= MAX_ATTACHMENTS) break;
            String type = getContentResolver().getType(uri);
            final boolean isVideo = type != null && type.startsWith("video/");
            final boolean isImage = type != null && type.startsWith("image/");
            if (!isVideo && !isImage) continue;
            final MediaItem item = new MediaItem();
            item.loading = true;
            pendingMedia.add(item);
            renderAttachments();
            setNote(t("processing"));
            pool.execute(() -> {
                try {
                    if (isVideo) {
                        List<String> frames = MediaUtil.videoFrames(this, uri, (done, all) ->
                                runOnUiThread(() -> setNote(t("mediaProgressVideo", "done", done, "all", all))));
                        item.kind = "video";
                        item.preview = frames.get(0);
                        item.frames = frames;
                    } else {
                        String d = MediaUtil.imageToDataUrl(this, uri);
                        item.kind = "image";
                        item.preview = d;
                        item.frames.add(d);
                    }
                    item.loading = false;
                    runOnUiThread(() -> {
                        setNote("");
                        renderAttachments();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        pendingMedia.remove(item);
                        setNote(t("mediaError"));
                        renderAttachments();
                    });
                }
            });
        }
    }

    private void renderAttachments() {
        attachmentsRow.removeAllViews();
        if (pendingMedia.isEmpty()) {
            attachmentsScroll.setVisibility(View.GONE);
            return;
        }
        attachmentsScroll.setVisibility(View.VISIBLE);
        for (final MediaItem item : pendingMedia) {
            if (item.loading) {
                TextView chip = chipBtn(t("processing"), C_MUTED, C_PANEL2, C_BORDER, 12);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, dp(8), 0);
                attachmentsRow.addView(chip, lp);
                continue;
            }
            FrameLayout chip = new FrameLayout(this);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(round(C_PANEL2, 12));
            iv.setClipToOutline(true);
            chip.addView(iv, new FrameLayout.LayoutParams(dp(64), dp(64)));
            loadImageInto(iv, item.preview);
            TextView rm = textView("✕", 10, Color.WHITE, true);
            rm.setGravity(Gravity.CENTER);
            rm.setBackground(round(0xCC000000, 10));
            rm.setClickable(true);
            rm.setContentDescription(t("removeMedia"));
            rm.setOnClickListener(v -> {
                pendingMedia.remove(item);
                renderAttachments();
            });
            FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP | Gravity.END);
            chip.addView(rm, rlp);
            if ("video".equals(item.kind)) {
                TextView badge = textView("▶ " + item.frames.size(), 10, Color.WHITE, true);
                badge.setBackground(round(0xAA000000, 6));
                badge.setPadding(dp(4), dp(1), dp(4), dp(1));
                chip.addView(badge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START));
            }
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(64), dp(64));
            clp.setMargins(0, 0, dp(8), 0);
            attachmentsRow.addView(chip, clp);
        }
    }

    /* =====================================================================
     *  Sending messages
     * ===================================================================== */

    private void sendMessage(String text) {
        final String prompt = text == null ? "" : text.trim();
        if (prompt.isEmpty() || busy) return;

        final JSONObject chat = ensureChat();
        JSONArray loadedMsgs = chat.optJSONArray("messages");
        if (loadedMsgs == null) {
            loadedMsgs = new JSONArray();
            try { chat.put("messages", loadedMsgs); } catch (Exception ignored) { }
        }
        final JSONArray chatMsgs = loadedMsgs;
        if (chatMsgs.length() == 0) {
            try {
                chat.put("title", prompt.length() > 42 ? prompt.substring(0, 42) + "…" : prompt);
            } catch (Exception ignored) { }
        }
        final List<MediaItem> attached = new ArrayList<>();
        for (MediaItem m : pendingMedia) {
            if (!m.loading && ("image".equals(m.kind) || "video".equals(m.kind))) attached.add(m);
        }
        pendingMedia.clear();
        renderAttachments();
        setNote("");

        JSONObject userMsg = new JSONObject();
        try {
            userMsg.put("role", "user");
            userMsg.put("content", prompt);
            userMsg.put("ts", System.currentTimeMillis());
            JSONArray imgs = new JSONArray();
            JSONArray frames = new JSONArray();
            for (MediaItem m : attached) {
                if ("image".equals(m.kind)) imgs.put(m.preview);
                else if ("video".equals(m.kind)) for (String f : m.frames) frames.put(f);
            }
            if (imgs.length() > 0) userMsg.put("images", imgs);
            if (frames.length() > 0) userMsg.put("frames", frames);
            chatMsgs.put(userMsg);
        } catch (Exception ignored) { }

        store.saveChats();
        renderChatList();
        renderHeader();
        welcome.setVisibility(View.GONE);
        Bubble ub = makeUserBubble(prompt, strList(userMsg.optJSONArray("images")), strList(userMsg.optJSONArray("frames")));
        messagesBox.addView(ub.row, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 10));
        scrollToBottom();

        input.setText("");
        setBusy(true);

        final Bubble holder = makeAssistantBubble();
        TextView typing = textView("•••", 18, C_MUTED, true);
        holder.bubble.addView(typing);
        messagesBox.addView(holder.row, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 12));
        scrollToBottom();

        final Generation gen = attached.isEmpty() ? detectGeneration(prompt) : null;
        pool.execute(() -> {
            String answer = "";
            boolean isError = false;
            JSONObject generated = null;
            BuildResult built = null;
            try {
                if (gen != null && "image".equals(gen.kind) && !"off".equals(store.settings.optString("imageService", "pollinations"))) {
                    setHolderText(holder, t("generatingImage"));
                    generated = generateImage(gen.prompt);
                    answer = t("imageReady");
                } else if (gen != null && "video".equals(gen.kind)) {
                    setHolderText(holder, t("generatingVideo"));
                    generated = generateVideo(gen.prompt, st -> setHolderText(holder,
                            t("generatingVideo") + (st.isEmpty() ? "" : " · " + st)));
                    answer = generated.has("saved") ? t("videoSaved", "path", generated.optString("saved"))
                            : t("videoReady");
                } else if (!isConfigured()) {
                    answer = demoReply(prompt);
                } else {
                    answer = callChat(chatMsgs);
                    if (store.settings.optBoolean("buildMode", false)) {
                        built = autoBuildFix(chatMsgs, answer, holder);
                        if (built != null) answer = built.answer;
                    }
                }
            } catch (Exception e) {
                isError = true;
                String message = e.getMessage() == null ? String.valueOf(e) : e.getMessage();
                answer = gen != null ? message : t("connError", "err", message);
            }

            final String fAnswer = answer;
            final boolean fErr = isError;
            final JSONObject fGen = generated;
            final BuildResult fBuilt = built;
            if (fBuilt == null) {
                try {
                    JSONObject reply = new JSONObject();
                    reply.put("role", "assistant");
                    reply.put("content", fAnswer);
                    reply.put("ts", System.currentTimeMillis());
                    if (fErr) reply.put("error", true);
                    if (fGen != null) reply.put("generated", fGen);
                    chatMsgs.put(reply);
                } catch (Exception ignored) { }
                store.saveChats();
            }
            runOnUiThread(() -> {
                fillAssistantBubble(holder.bubble, fAnswer, fGen, fBuilt, fErr, null, false);
                scrollToBottom();
                setBusy(false);
                input.requestFocus();
            });
        });
    }

    private void setHolderText(final Bubble holder, final String text) {
        runOnUiThread(() -> {
            holder.bubble.removeAllViews();
            TextView tv = textView(text, 15, C_TEXT, false);
            tv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.8));
            holder.bubble.addView(tv);
            scrollToBottom();
        });
    }

    private String demoReply(String prompt) {
        String[][] samples = {
                {"demoError", "(?i)خطا|error|undefined|map|erreur|fehler|ошибк|שגיאה"},
                {"demoCode", "(?i)جاوااسکریپت|javascript|کد|تابع|function|code|fonction|funktion|код|функц|קוד|פונקציה"},
                {"demoText", "(?i)متن|معرفی|محصول|product|texte|produit|produkt|текст|продукт|טקסט|מוצר"},
                {"demoPlan", "(?i)برنامه|یادگیری|۳۰|30|learn|plan|apprendre|lernen|план|обучен|תוכנית|ללמוד"}};
        String reply = null;
        for (String[] s : samples) {
            if (Pattern.compile(s[1]).matcher(prompt).find()) {
                reply = "demoCode".equals(s[0])
                        ? t("demoCodeIntro") + "\n\n```js\n" + JALALI_CODE + "\n```\n\n" + t("demoCodeOutro")
                        : t(s[0]);
                break;
            }
        }
        if (reply == null) reply = t("demoFallback", "prompt", prompt);
        try { Thread.sleep(450); } catch (InterruptedException ignored) { }
        return reply + t("demoNote");
    }

    private boolean isConfigured() {
        String base = store.settings.optString("baseUrl", "");
        String model = store.settings.optString("model", "");
        if (base.isEmpty() || model.isEmpty()) return false;
        if ("pollinations".equals(currentProvider())) return true;
        return !store.settings.optString("apiKey", "").isEmpty();
    }

    private String currentProvider() {
        String p = store.settings.optString("provider", "");
        if (!p.isEmpty()) return p;
        String u = store.settings.optString("baseUrl", "");
        if (u.isEmpty()) return "custom";
        for (String id : PROVIDERS.keySet()) {
            String base = PROVIDERS.get(id)[1];
            if (!base.isEmpty() && u.startsWith(base)) return id;
        }
        return "custom";
    }

    private String callChat(JSONArray messages) throws Exception {
        String base = store.settings.optString("baseUrl", "").replaceAll("/+$", "");
        String url = base + "/chat/completions";
        String sysBase = store.settings.optString("systemPrompt", "");
        if (sysBase.isEmpty()) sysBase = t("defaultPrompt");
        if (store.settings.optBoolean("buildMode", false)) sysBase = sysBase + "\n\n" + BUILD_PROMPT;
        JSONObject payload = new JSONObject();
        payload.put("model", store.settings.optString("model", ""));
        payload.put("stream", true);
        JSONArray arr = new JSONArray();
        JSONObject sys = new JSONObject();
        sys.put("role", "system");
        sys.put("content", sysBase);
        arr.put(sys);
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.optJSONObject(i);
            if (m == null) continue;
            JSONObject out = new JSONObject();
            out.put("role", m.optString("role", "user"));
            out.put("content", buildMessageContent(m));
            arr.put(out);
        }
        payload.put("messages", arr);
        return Api.chat(url, store.settings.optString("apiKey", ""), payload, currentLang);
    }

    private Object buildMessageContent(JSONObject m) throws Exception {
        JSONArray imgs = new JSONArray();
        JSONArray a = m.optJSONArray("images");
        if (a != null) for (int i = 0; i < a.length(); i++) imgs.put(a.opt(i));
        JSONArray frames = m.optJSONArray("frames");
        if (frames != null) for (int i = 0; i < frames.length(); i++) imgs.put(frames.opt(i));
        if (imgs.length() == 0) return m.optString("content", "");
        String text = m.optString("content", "");
        if (frames != null && frames.length() > 0) {
            text += "\n\n(" + t("videoFramesContext", "n", frames.length()) + ")";
        }
        JSONArray parts = new JSONArray();
        JSONObject tp = new JSONObject();
        tp.put("type", "text");
        tp.put("text", text);
        parts.put(tp);
        for (int i = 0; i < imgs.length(); i++) {
            JSONObject ip = new JSONObject();
            ip.put("type", "image_url");
            JSONObject iu = new JSONObject();
            iu.put("url", imgs.optString(i));
            ip.put("image_url", iu);
            parts.put(ip);
        }
        return parts;
    }

    /* =====================================================================
     *  Image / video generation
     * ===================================================================== */

    private static class Generation {
        String kind;
        String prompt;
    }

    private static final Pattern[] VIDEO_PATTERNS = {
            Pattern.compile("(?:ویدیو|فیلم|کلیپ)[^\\n]{0,40}(?:بساز|تولید کن|درست کن)"),
            Pattern.compile("(?:بساز|تولید کن|درست کن|تولید|ساخت)[^\\n]{0,20}(?:ویدیو|فیلم|کلیپ)"),
            Pattern.compile("\\b(?:generate|create|make)\\b[^\\n]{0,30}\\b(?:video|clip|movie)s?\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bvideo\\s*[:：]", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:أنشئ|انشئ|ولّد|اصنع)[^\\n]{0,20}(?:فيديو|فیدیو|مقطع)"),
            Pattern.compile("(?:génère|genere|crée|cree)[^\\n]{0,30}(?:vidéo|video|clip)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:erstelle|generiere)[^\\n]{0,30}(?:video|clip)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:создай|сгенерируй)[^\\n]{0,30}(?:видео|ролик|клип)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:צור|הפק)[^\\n]{0,20}(?:סרטון|וידאו)")};

    private static final Pattern[] IMAGE_PATTERNS = {
            Pattern.compile("(?:عکس|تصویر|نقاشی)[^\\n]{0,40}(?:بساز|بکش|تولید کن|درست کن)"),
            Pattern.compile("(?:بساز|بکش|تولید کن|درست کن|تولید|ساخت)[^\\n]{0,20}(?:عکس|تصویر|نقاشی)"),
            Pattern.compile("\\b(?:generate|create|make|draw)\\b[^\\n]{0,30}\\b(?:image|picture|photo|drawing|illustration)s?\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bimage\\s*[:：]", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:ارسم|أنشئ|انشئ|ولّد)[^\\n]{0,20}(?:صورة|صوره|رسماً|رسم)"),
            Pattern.compile("(?:génère|genere|crée|cree|dessine)[^\\n]{0,30}(?:image|photo|dessin)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:erstelle|zeichne|generiere)[^\\n]{0,30}(?:bild|foto|zeichnung)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:нарисуй|сгенерируй|создай)[^\\n]{0,30}(?:изображение|картинку|фото|рисунок)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:צור|צייר|הפק)[^\\n]{0,20}(?:תמונה|ציור)")};

    private static Generation detectGeneration(String prompt) {
        for (Pattern p : VIDEO_PATTERNS) {
            if (p.matcher(prompt).find()) {
                Generation g = new Generation();
                g.kind = "video";
                g.prompt = cleanGenPrompt(prompt);
                return g;
            }
        }
        for (Pattern p : IMAGE_PATTERNS) {
            if (p.matcher(prompt).find()) {
                Generation g = new Generation();
                g.kind = "image";
                g.prompt = cleanGenPrompt(prompt);
                return g;
            }
        }
        return null;
    }

    private static String cleanGenPrompt(String text) {
        String p = text == null ? "" : text.trim();
        Matcher m = Pattern.compile("^[^\\s:：]{1,16}\\s*[:：]\\s*([\\s\\S]+)$").matcher(p);
        return m.matches() ? m.group(1).trim() : p;
    }

    private String openRouterKey() {
        String k = store.settings.optString("openrouterKey", "");
        if (!k.isEmpty()) return k;
        if (store.settings.optString("baseUrl", "").contains("openrouter.ai")) {
            return store.settings.optString("apiKey", "");
        }
        return "";
    }

    private JSONObject generateImage(String prompt) throws Exception {
        String service = store.settings.optString("imageService", "pollinations");
        if ("off".equals(service)) throw new Exception(t("imageOff"));
        JSONObject gen = new JSONObject();
        gen.put("kind", "image");
        if ("openrouter".equals(service)) {
            String key = openRouterKey();
            if (key.isEmpty()) throw new Exception(t("openrouterKeyMissing"));
            String model = store.settings.optString("imageModel", DEFAULT_IMAGE_MODEL).trim();
            if (model.isEmpty()) model = DEFAULT_IMAGE_MODEL;
            JSONObject body = new JSONObject();
            body.put("model", model);
            body.put("prompt", prompt);
            body.put("response_format", "url");
            Api.Res res = Api.request("POST", OPENROUTER_BASE + "/images/generations", key, body.toString());
            if (res.status < 200 || res.status >= 300) throw new Exception(Api.errorMessage(res, currentLang));
            JSONObject data = Api.parseJson(res.text);
            JSONArray arr = data == null ? null : data.optJSONArray("data");
            JSONObject item = arr == null || arr.length() == 0 ? null : arr.optJSONObject(0);
            if (item == null) throw new Exception(t("genFailed"));
            if (!item.optString("url", "").isEmpty()) {
                gen.put("url", item.optString("url"));
                return gen;
            }
            if (!item.optString("b64_json", "").isEmpty()) {
                gen.put("url", "data:image/png;base64," + item.optString("b64_json"));
                return gen;
            }
            throw new Exception(t("genFailed"));
        }
        String url = POLLINATIONS_IMAGE + java.net.URLEncoder.encode(prompt, "UTF-8")
                + "?width=1024&height=1024&nologo=true&seed=" + (long) (Math.random() * 1e9);
        Api.downloadBytes(url, null, 90000);
        gen.put("url", url);
        return gen;
    }

    private JSONObject generateVideo(String prompt, StatusListener statusCb) throws Exception {
        String key = openRouterKey();
        if (key.isEmpty()) throw new Exception(t("videoNoKey"));
        String model = store.settings.optString("videoModel", DEFAULT_VIDEO_MODEL).trim();
        if (model.isEmpty()) model = DEFAULT_VIDEO_MODEL;
        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("prompt", prompt);
        Api.Res res = Api.request("POST", OPENROUTER_BASE + "/videos", key, body.toString());
        if (res.status < 200 || res.status >= 300) throw new Exception(Api.errorMessage(res, currentLang));
        JSONObject job = Api.parseJson(res.text);
        if (job == null || job.optString("id", "").isEmpty()) throw new Exception(t("videoFailed"));
        String pollUrl = job.optString("polling_url", "");
        if (pollUrl.isEmpty()) {
            pollUrl = OPENROUTER_BASE + "/videos/" + java.net.URLEncoder.encode(job.optString("id"), "UTF-8");
        }
        for (int i = 0; i < 120; i++) {
            Thread.sleep(i == 0 ? 8000 : 10000);
            Api.Res r = Api.request("GET", pollUrl, key, null);
            if (r.status < 200 || r.status >= 300) throw new Exception(Api.errorMessage(r, currentLang));
            JSONObject st = Api.parseJson(r.text);
            if (st == null) st = new JSONObject();
            String status = st.optString("status", "");
            if (statusCb != null) statusCb.onStatus(status);
            if ("completed".equals(status)) {
                JSONArray urls = st.optJSONArray("urls");
                String signed = urls != null && urls.length() > 0 ? urls.optString(0, "") : "";
                if (!signed.isEmpty()) {
                    JSONObject gen = new JSONObject();
                    gen.put("kind", "video");
                    gen.put("url", signed);
                    return gen;
                }
                JSONArray unsigned = st.optJSONArray("unsigned_urls");
                String u = unsigned != null && unsigned.length() > 0 ? unsigned.optString(0, "") : "";
                if (!u.isEmpty()) {
                    String saved = Files.saveVideo(this, u, key);
                    JSONObject gen = new JSONObject();
                    gen.put("kind", "video");
                    gen.put("saved", saved);
                    return gen;
                }
                throw new Exception(t("videoFailed"));
            }
            if ("failed".equals(status) || "cancelled".equals(status) || "expired".equals(status)) {
                String err = st.optString("error", "");
                throw new Exception(t("videoFailed") + (err.isEmpty() ? "" : " — " + (err.length() > 160 ? err.substring(0, 160) : err)));
            }
        }
        throw new Exception(t("genTimeout"));
    }

    private interface StatusListener {
        void onStatus(String status);
    }

    /* =====================================================================
     *  Build mode
     * ===================================================================== */

    private static class BuildResult {
        String answer;
        String code;
        String kind;
        List<String> errors = new ArrayList<>();
        boolean ran;
    }

    private static String runKindFor(String lang) {
        String l = lang == null ? "" : lang.trim().toLowerCase();
        if (l.equals("html") || l.equals("htm")) return "html";
        if (l.equals("svg")) return "svg";
        if (l.equals("js") || l.equals("javascript") || l.equals("mjs") || l.equals("cjs")) return "js";
        return null;
    }

    private static String buildTermuxKind(String lang) {
        String l = lang == null ? "" : lang.trim().toLowerCase();
        switch (l) {
            case "python": case "py": case "python3": return "python";
            case "node": case "nodejs": return "node";
            case "bash": case "sh": case "shell": case "zsh": return "bash";
            default: return null;
        }
    }

    private BuildResult extractBuildBlock(String answer) {
        if (answer == null) return null;
        Matcher m = Pattern.compile("```([^\\n`]*)\\n([\\s\\S]*?)```").matcher(answer);
        BuildResult fallback = null;
        while (m.find()) {
            String lang = m.group(1) == null ? "" : m.group(1).trim();
            String code = m.group(2) == null ? "" : m.group(2).replaceAll("\\s+$", "");
            if (code.trim().isEmpty()) continue;
            if ("html".equals(runKindFor(lang))) {
                BuildResult r = new BuildResult();
                r.code = code;
                r.kind = "html";
                return r;
            }
            String tk = buildTermuxKind(lang);
            if (tk != null && fallback == null) {
                fallback = new BuildResult();
                fallback.code = code;
                fallback.kind = tk;
            }
        }
        return fallback;
    }

    private BuildResult autoBuildFix(JSONArray messages, String firstAnswer, Bubble holder) throws Exception {
        final String lang = currentLang;
        BuildResult first = extractBuildBlock(firstAnswer);
        if (first == null) return null;
        String answer = firstAnswer;
        String code = first.code;
        String kind = first.kind;
        List<String> errors = new ArrayList<>();
        boolean ran = false;
        int rounds = 0;

        try {
            JSONObject am = new JSONObject();
            am.put("role", "assistant");
            am.put("content", answer);
            am.put("ts", System.currentTimeMillis());
            messages.put(am);
        } catch (Exception ignored) { }
        while (true) {
            showBuildStatus(holder, answer, I18n.t(lang, "buildTesting"), false);
            boolean testRan;
            if ("html".equals(kind)) {
                errors = testHtml(code);
                testRan = true;
            } else {
                TermuxTest t = testTermuxCode(code, kind);
                errors = t.errors;
                testRan = t.ran;
            }
            ran = ran || testRan;
            if (!testRan || errors.isEmpty() || rounds >= MAX_BUILD_ROUNDS) break;
            showBuildStatus(holder, answer, I18n.t(lang, "buildFixing", "n", errors.size()), true);
            String where = "html".equals(kind)
                    ? "The HTML page was executed in a browser. Console errors:"
                    : "The " + kind + " code was executed in Termux on the phone. Output and errors:";
            String fence = "html".equals(kind) ? "html" : "python".equals(kind) ? "python" : "node".equals(kind) ? "js" : "bash";
            StringBuilder fix = new StringBuilder("AUTOMATED TEST RESULT (from the app's built-in runner):\n" + where + "\n");
            for (String e : errors) fix.append("- ").append(e).append("\n");
            fix.append("\nFix every error. Return the COMPLETE corrected, self-contained code again in one ```")
                    .append(fence).append(" code block.");
            try {
                JSONObject fm = new JSONObject();
                fm.put("role", "user");
                fm.put("content", fix.toString());
                fm.put("ts", System.currentTimeMillis());
                fm.put("auto", true);
                messages.put(fm);
            } catch (Exception ignored) { }
            store.saveChats();
            String next;
            try {
                next = callChat(messages);
            } catch (Exception e) {
                messages.remove(messages.length() - 1);
                throw e;
            }
            BuildResult nb = extractBuildBlock(next);
            if (nb == null) {
                messages.remove(messages.length() - 1);
                break;
            }
            answer = next;
            code = nb.code;
            kind = nb.kind;
            rounds++;
            try {
                JSONObject am = new JSONObject();
                am.put("role", "assistant");
                am.put("content", answer);
                am.put("ts", System.currentTimeMillis());
                messages.put(am);
            } catch (Exception ignored) { }
            store.saveChats();
        }
        BuildResult r = new BuildResult();
        r.answer = answer;
        r.code = code;
        r.kind = kind;
        r.errors = errors;
        r.ran = ran;
        return r;
    }

    private void showBuildStatus(final Bubble holder, final String answer, final String status, final boolean err) {
        runOnUiThread(() -> {
            fillAssistantBubble(holder.bubble, answer, null, null, false, status, err);
            scrollToBottom();
        });
    }

    private static class TermuxTest {
        boolean ran;
        List<String> errors = new ArrayList<>();
    }

    private TermuxTest testTermuxCode(final String code, final String kind) {
        TermuxTest out = new TermuxTest();
        final CountDownLatch latch = new CountDownLatch(1);
        final Object[][] res = new Object[1][1];
        termuxRunner.run(kind, code, (ok, stdout, stderr, exitCode, errmsg) -> {
            res[0] = new Object[]{ok, stdout, stderr, exitCode, errmsg};
            latch.countDown();
        });
        try {
            if (!latch.await(180, TimeUnit.SECONDS)) return out;
        } catch (InterruptedException e) {
            return out;
        }
        Object[] r = res[0];
        if (r == null) return out;
        boolean ok = (Boolean) r[0];
        String stdout = String.valueOf(r[1]);
        String stderr = String.valueOf(r[2]);
        int exitCode = (Integer) r[3];
        String errmsg = String.valueOf(r[4]);
        String low = errmsg.toLowerCase();
        if (!ok) {
            if ("NO_BRIDGE".equals(errmsg) || "NO_TERMUX".equals(errmsg) || "NO_PERMISSION".equals(errmsg)
                    || errmsg.startsWith("START_FAILED") || low.contains("allow-external-apps")
                    || low.contains("allow_external_apps")) {
                out.ran = false;
                return out;
            }
            out.ran = true;
            out.errors.add("Termux error: " + (errmsg.length() > 300 ? errmsg.substring(0, 300) : errmsg));
            return out;
        }
        out.ran = true;
        if (exitCode != 0) out.errors.add("exit code " + exitCode);
        List<String> errLines = new ArrayList<>();
        for (String l : stderr.split("\\r?\\n")) if (!l.trim().isEmpty()) errLines.add(l.trim());
        List<String> outLines = new ArrayList<>();
        for (String l : stdout.split("\\r?\\n")) if (!l.trim().isEmpty()) outLines.add(l.trim());
        List<String> pick = !errLines.isEmpty() ? errLines : (exitCode != 0 ? outLines : new ArrayList<>());
        for (int i = 0; i < pick.size() && i < 12; i++) {
            String l = pick.get(i);
            out.errors.add(l.length() > 300 ? l.substring(0, 300) : l);
        }
        return out;
    }

    private List<String> testHtml(final String code) {
        final List<String> errors = Collections.synchronizedList(new ArrayList<>());
        final boolean[] done = new boolean[1];
        final WebView[] holder = new WebView[1];
        final String doc = buildTestDoc(code);
        runOnUiThread(() -> {
            try {
                WebView w = new WebView(this);
                WebSettings s = w.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setAllowFileAccess(false);
                w.addJavascriptInterface(new TestBridge(errors), "BuffyRunner");
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(2), dp(2), Gravity.TOP | Gravity.START);
                root.addView(w, lp);
                holder[0] = w;
                w.loadDataWithBaseURL("https://appassets.androidplatform.net/", doc, "text/html", "utf-8", null);
                w.postDelayed(() -> {
                    try {
                        root.removeView(w);
                        w.destroy();
                    } catch (Exception ignored) { }
                    done[0] = true;
                }, 4000);
            } catch (Exception e) {
                done[0] = true;
            }
        });
        long end = System.currentTimeMillis() + 9000;
        try {
            while (!done[0] && System.currentTimeMillis() < end) Thread.sleep(100);
        } catch (InterruptedException ignored) { }
        if (!done[0]) {
            runOnUiThread(() -> {
                if (holder[0] != null) {
                    try {
                        root.removeView(holder[0]);
                        holder[0].destroy();
                    } catch (Exception ignored) { }
                }
            });
        }
        return new ArrayList<>(errors);
    }

    private String buildTestDoc(String code) {
        String shim = "<script>(function(){"
                + "function send(kind,text){try{BuffyRunner.log(kind,String(text).slice(0,4000));}catch(e){}}"
                + "function fmt(a){var o=[];for(var i=0;i<a.length;i++){var x=a[i];if(typeof x===\"string\")o.push(x);else{try{o.push(JSON.stringify(x));}catch(e){o.push(String(x));}}}return o.join(\" \");}"
                + "var levels=[\"log\",\"info\",\"warn\",\"error\"];"
                + "for(var i=0;i<levels.length;i++){(function(lv,orig){console[lv]=function(){send(lv===\"warn\"?\"warn\":(lv===\"error\"?\"error\":\"log\"),fmt(arguments));try{return orig.apply(console,arguments);}catch(e){}};})(levels[i],console[levels[i]]||function(){});}"
                + "window.onerror=function(msg,src,line,col,err){send(\"error\",(err&&err.message?err.message:msg)+(line?\" (line \"+line+\")\":\"\"));return false;};"
                + "window.addEventListener(\"unhandledrejection\",function(e){var r=e.reason;send(\"error\",\"Unhandled promise: \"+(r&&r.message?r.message:String(r)));});"
                + "})();<\\/script>";
        String doc = code;
        if (doc.matches("(?is).*<head[^>]*>.*")) return doc.replaceFirst("(?i)<head[^>]*>", "$0" + shim);
        if (doc.matches("(?is).*<html[^>]*>.*")) return doc.replaceFirst("(?i)<html[^>]*>", "$0" + shim);
        if (doc.matches("(?is).*<!doctype[^>]*>.*")) return doc.replaceFirst("(?i)<!doctype[^>]*>", "$0" + shim);
        return shim + doc;
    }

    private void renderBuildBtn() {
        if (buildBtn == null) return;
        boolean on = store.settings.optBoolean("buildMode", false);
        buildBtn.setTextColor(on ? Color.WHITE : C_TEXT);
        buildBtn.setBackground(on ? round(C_ACCENT, 12, C_ACCENT, true) : round(C_PANEL2, 12, C_BORDER, true));
    }

    private void toggleBuildMode() {
        boolean on = !store.settings.optBoolean("buildMode", false);
        try { store.settings.put("buildMode", on); } catch (Exception ignored) { }
        store.saveSettings();
        renderBuildBtn();
        setNote(t(on ? "buildOn" : "buildOff"));
    }

    private void openRunner(String kind, String lang, String code) {
        Intent i = new Intent(this, RunnerActivity.class);
        i.putExtra(RunnerActivity.EXTRA_KIND, kind);
        i.putExtra(RunnerActivity.EXTRA_LANG, lang);
        i.putExtra(RunnerActivity.EXTRA_CODE, code);
        startActivity(i);
    }

    /* =====================================================================
     *  Voice input & read aloud
     * ===================================================================== */

    private void startVoice() {
        if (voicePending) {
            voicePending = false;
            micBtn.setBackground(round(C_PANEL2, 12, C_BORDER, true));
            setNote("");
            return;
        }
        setNote("");
        voicePending = true;
        micBtn.setBackground(round(0xFF32233A, 12, C_RED, true));
        setNote(t("voiceListening"));
        startVoiceIntent();
    }

    private void startVoiceIntent() {
        voiceLang = currentLang;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            try {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, VOICE_PERMISSION_REQUEST);
            } catch (Exception e) {
                voiceDone("", "FAILED");
            }
            return;
        }
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeFor(voiceLang).toLanguageTag());
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeFor(voiceLang).toLanguageTag());
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            startActivityForResult(i, VOICE_REQUEST);
        } catch (Exception e) {
            voiceDone("", e instanceof android.content.ActivityNotFoundException ? "UNSUPPORTED" : "FAILED");
        }
    }

    private void handleVoiceResult(int resultCode, Intent data) {
        if (resultCode == RESULT_OK && data != null) {
            ArrayList<String> list = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (list != null && !list.isEmpty() && list.get(0) != null && !list.get(0).trim().isEmpty()) {
                voiceDone(list.get(0), "");
            } else {
                voiceDone("", "EMPTY");
            }
            return;
        }
        voiceDone("", resultCode == RESULT_CANCELED ? "CANCELED" : "FAILED");
    }

    private void voiceDone(String text, String err) {
        voicePending = false;
        micBtn.setBackground(round(C_PANEL2, 12, C_BORDER, true));
        if (text != null && !text.isEmpty()) {
            String cur = input.getText().toString();
            String add = (cur.isEmpty() || cur.endsWith(" ") || cur.endsWith("\n")) ? text : " " + text;
            input.setText(cur + add);
            input.setSelection(input.getText().length());
            input.requestFocus();
            setNote("");
            return;
        }
        if ("DENIED".equals(err)) setNote(t("voiceDenied"));
        else if ("UNSUPPORTED".equals(err)) setNote(t("voiceUnsupported"));
        else if ("EMPTY".equals(err) || "FAILED".equals(err)) setNote(t("voiceFailed"));
        else setNote("");
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == VOICE_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceIntent();
            } else {
                voiceDone("", "DENIED");
            }
            return;
        }
        if (termuxRunner != null) termuxRunner.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    private void toggleSpeak(TextView btn, String raw) {
        if (speaking && speakingBtn == btn) {
            stopSpeaking();
            return;
        }
        clearSpeaking();
        String clean = Markdown.plain(raw);
        if (clean.isEmpty()) return;
        speakingBtn = btn;
        speaking = true;
        speak(clean, currentLang);
        updateSpeakButton();
    }

    private void updateSpeakButton() {
        if (speakingBtn == null) return;
        if (speaking) {
            speakingBtn.setText("⏹ " + t("stopSpeak"));
            speakingBtn.setTextColor(C_ACCENT);
        } else {
            speakingBtn.setText("🔊 " + t("speak"));
            speakingBtn.setTextColor(C_MUTED);
        }
    }

    private void clearSpeaking() {
        if (speakingBtn != null) {
            speakingBtn.setText("🔊 " + t("speak"));
            speakingBtn.setTextColor(C_MUTED);
        }
        speakingBtn = null;
        speaking = false;
    }

    private void stopSpeaking() {
        pendingSpeak = null;
        if (tts != null) {
            try { tts.stop(); } catch (Exception ignored) { }
        }
        clearSpeaking();
    }

    private void speak(String text, String lang) {
        String clean = cleanForSpeech(text);
        if (clean.isEmpty()) {
            clearSpeaking();
            return;
        }
        if (clean.length() > 4000) clean = clean.substring(0, 4000);
        pendingSpeak = clean;
        pendingSpeakLang = lang;
        if (tts == null) {
            try {
                tts = new TextToSpeech(this, status -> {
                    if (status != TextToSpeech.SUCCESS || tts == null) return;
                    ttsReady = true;
                    runOnUiThread(() -> {
                        if (pendingSpeak != null) {
                            String tx = pendingSpeak;
                            String l = pendingSpeakLang;
                            pendingSpeak = null;
                            speakNow(tx, l);
                        }
                    });
                });
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) {
                        runOnUiThread(() -> { if (speaking) clearSpeaking(); });
                    }
                    @Override public void onError(String id) {
                        runOnUiThread(() -> { if (speaking) clearSpeaking(); });
                    }
                });
            } catch (Exception e) {
                tts = null;
                clearSpeaking();
                return;
            }
        }
        if (ttsReady && tts != null) {
            String tx = pendingSpeak;
            String l = pendingSpeakLang;
            pendingSpeak = null;
            if (tx != null) speakNow(tx, l);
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
            clearSpeaking();
        }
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

    private static String cleanForSpeech(String text) {
        String s = text.replaceAll("(?s)```.*?```", " ");
        s = s.replaceAll("`([^`]*)`", "$1");
        s = s.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", " ");
        s = s.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        s = s.replaceAll("[*_#>|]", " ");
        s = s.replaceAll("\\s+", " ");
        return s.trim();
    }

    /* =====================================================================
     *  Updates
     * ===================================================================== */

    private void checkForUpdate(final boolean manual) {
        updateCheckLabelState = "checking";
        if (manual && checkUpdateBtn != null) checkUpdateBtn.setText(t("checking"));
        UpdateManager.check(this, (rel, newer) -> {
            updateCheckLabelState = "";
            if (manual) {
                String label = newer ? t("updateAvailableLabel", "v", rel.version)
                        : (rel != null ? t("upToDate") : t("checkFailed"));
                if (checkUpdateBtn != null) {
                    checkUpdateBtn.setText(label);
                    checkUpdateBtn.postDelayed(() -> {
                        if (checkUpdateBtn != null) checkUpdateBtn.setText(t("checkUpdate"));
                    }, 5000);
                }
            }
            if (!newer || rel == null) return;
            latestUpdate = rel;
            String dismissed = getSharedPreferences("buffy_native", MODE_PRIVATE)
                    .getString(UPDATE_DISMISS_KEY, "");
            if (!manual && rel.version.equals(dismissed)) return;
            showUpdateBar(rel);
        });
    }

    private void showUpdateBar(UpdateManager.Release rel) {
        updateBar.setVisibility(View.VISIBLE);
        updateText.setText(t("updateAvailable", "v", rel.version));
        String first = rel.notes == null ? "" : rel.notes.split("\n")[0];
        if (first.length() > 120) first = first.substring(0, 120);
        updateSub.setText(first.isEmpty() ? t("updateSubDefault") : first);
        updateNowBtn.setEnabled(true);
        updateNowBtn.setText(t("updateNow"));
        updateLaterBtn.setVisibility(View.VISIBLE);
    }

    private void startUpdateDownload() {
        if (latestUpdate == null) return;
        if (latestUpdate.url == null || latestUpdate.url.isEmpty()) {
            if (latestUpdate.page != null && !latestUpdate.page.isEmpty()) openUrl(latestUpdate.page);
            return;
        }
        updateNowBtn.setEnabled(false);
        updateNowBtn.setText(t("downloading"));
        updateLaterBtn.setVisibility(View.GONE);
        updateSub.setText(t("fetching"));
        UpdateManager.downloadAndInstall(this, latestUpdate.url, (kind, detail) -> {
            switch (kind) {
                case "downloading":
                    updateNowBtn.setText(t("downloading"));
                    updateSub.setText(t("waitDownload"));
                    break;
                case "progress":
                    updateNowBtn.setText(t("downloadingPct", "n", detail));
                    break;
                case "installing":
                    updateNowBtn.setText(t("installing"));
                    updateSub.setText(t("confirmInstall"));
                    break;
                case "permission":
                    updateNowBtn.setEnabled(true);
                    updateNowBtn.setText(t("updateNow"));
                    updateLaterBtn.setVisibility(View.VISIBLE);
                    updateSub.setText(t("permissionMsg"));
                    break;
                default:
                    updateNowBtn.setEnabled(true);
                    updateNowBtn.setText(t("retry"));
                    updateLaterBtn.setVisibility(View.VISIBLE);
                    updateSub.setText(t("updateError"));
                    break;
            }
        });
    }

    /* =====================================================================
     *  Settings dialog
     * ===================================================================== */

    private EditText makeInput(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(C_MUTED);
        e.setTextColor(C_TEXT);
        e.setTextSize(14);
        e.setBackground(round(C_PANEL2, 12, C_BORDER, true));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setInputType(InputType.TYPE_CLASS_TEXT | (password ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        return e;
    }

    private LinearLayout fieldBox(String label, View field) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(4), 0, dp(6));
        TextView l = textView(label, 12, C_MUTED, false);
        l.setPadding(dp(2), 0, dp(2), dp(4));
        box.addView(l);
        box.addView(field);
        return box;
    }

    private Spinner makeSpinner(String[] labels, int selected) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(C_TEXT);
                tv.setTextSize(14);
                tv.setPadding(dp(10), dp(10), dp(10), dp(10));
                tv.setBackground(round(C_PANEL2, 12, C_BORDER, true));
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                tv.setTextColor(C_TEXT);
                tv.setBackgroundColor(C_PANEL2);
                tv.setPadding(dp(12), dp(10), dp(12), dp(10));
                return tv;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        if (selected >= 0 && selected < labels.length) sp.setSelection(selected);
        sp.setBackground(round(C_PANEL2, 12, C_BORDER, true));
        return sp;
    }

    private void openSettings(String provider, String modelId) {
        if (settingsDialog != null && settingsDialog.isShowing()) settingsDialog.dismiss();
        formProvider = provider != null ? provider : currentProvider();
        if (!PROVIDERS.containsKey(formProvider)) formProvider = "custom";
        final String provArg = provider;

        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        settingsDialog = d;

        ScrollView scroll = new ScrollView(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(round(C_PANEL, 20, C_BORDER, true));
        panel.setPadding(dp(16), dp(16), dp(16), dp(16));
        scroll.addView(panel);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = textView(t("settingsConn"), 18, C_TEXT, true);
        head.addView(title, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = chipBtn("✕", C_MUTED, C_PANEL2, C_BORDER, 13);
        close.setOnClickListener(v -> d.dismiss());
        head.addView(close);
        panel.addView(head);

        TextView desc = textView(t("settingsDesc"), 12, C_MUTED, false);
        desc.setPadding(0, dp(6), 0, dp(8));
        panel.addView(desc);

        // Language
        String[] langLabels = new String[langValues.length];
        langLabels[0] = t("languageSystem");
        for (int i = 1; i < langValues.length; i++) {
            String l = langValues[i];
            if ("fa".equals(l)) langLabels[i] = "فارسی";
            else if ("en".equals(l)) langLabels[i] = "English";
            else if ("ar".equals(l)) langLabels[i] = "العربية";
            else if ("fr".equals(l)) langLabels[i] = "Français";
            else if ("de".equals(l)) langLabels[i] = "Deutsch";
            else if ("ru".equals(l)) langLabels[i] = "Русский";
            else langLabels[i] = "עברית";
        }
        int langSel = 0;
        String curLangPref = store.settings.optString("language", "system");
        for (int i = 0; i < langValues.length; i++) if (langValues[i].equals(curLangPref)) langSel = i;
        languageSpin = makeSpinner(langLabels, langSel);
        panel.addView(fieldBox(t("languageLabel"), languageSpin));

        // Preset
        String[] presetLabels = {t("presetPlaceholder"), t("presetOpenRouter"), t("presetGemini"),
                t("presetGroq"), t("presetPollinations"), t("custom")};
        int presetSel = 0;
        for (int i = 0; i < PRESET_VALUES.length; i++) {
            if (PRESET_VALUES[i].equals(formProvider)) presetSel = i;
        }
        presetSpin = makeSpinner(presetLabels, presetSel);
        panel.addView(fieldBox(t("presetLabel"), presetSpin));

        baseUrlIn = makeInput("https://openrouter.ai/api/v1", false);
        baseUrlIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        String base = provArg != null && PROVIDERS.containsKey(provArg) ? PROVIDERS.get(provArg)[1]
                : store.settings.optString("baseUrl", "");
        baseUrlIn.setText(base);
        panel.addView(fieldBox(t("baseUrlLabel"), baseUrlIn));

        modelIn = makeInput(t("modelPlaceholder"), false);
        modelIn.setText(modelId != null ? modelId : store.settings.optString("model", ""));
        panel.addView(fieldBox(t("modelLabel"), modelIn));

        // API key
        apiKeyIn = makeInput(t("apiKeyPlaceholder"), true);
        String keyVal;
        if (provArg != null) {
            JSONObject keys = store.settings.optJSONObject("keys");
            keyVal = keys == null ? "" : keys.optString(provArg, "");
        } else {
            keyVal = store.settings.optString("apiKey", "");
        }
        apiKeyIn.setText(keyVal);
        LinearLayout keyRow = new LinearLayout(this);
        keyRow.setOrientation(LinearLayout.HORIZONTAL);
        keyRow.addView(apiKeyIn, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView toggle = chipBtn("👁", C_MUTED, C_PANEL2, C_BORDER, 14);
        toggle.setContentDescription(t("showKey"));
        toggle.setOnClickListener(v -> {
            if ((apiKeyIn.getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0) {
                apiKeyIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            } else {
                apiKeyIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            }
            apiKeyIn.setSelection(apiKeyIn.getText().length());
        });
        keyRow.addView(toggle, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0, 0));
        LinearLayout keyBox = new LinearLayout(this);
        keyBox.setOrientation(LinearLayout.VERTICAL);
        TextView keyLabel = textView(t("apiKeyLabel"), 12, C_MUTED, false);
        keyLabel.setPadding(dp(2), 0, dp(2), dp(4));
        keyBox.addView(keyLabel);
        keyBox.addView(keyRow);
        keyHelpView = textView("", 12, C_ACCENT, false);
        keyHelpView.setPadding(dp(2), dp(4), dp(2), dp(2));
        keyHelpView.setClickable(true);
        keyBox.addView(keyHelpView);
        TextView keyNote = textView(t("keyNote"), 11, C_MUTED, false);
        keyNote.setPadding(dp(2), dp(2), dp(2), dp(4));
        keyBox.addView(keyNote);
        keyBox.setPadding(0, dp(4), 0, dp(6));
        panel.addView(keyBox);

        // Image service
        String[] imgLabels = {t("imageServicePollinations"), t("imageServiceOpenRouter"), t("imageServiceOff")};
        int imgSel = 0;
        String curImg = store.settings.optString("imageService", "pollinations");
        for (int i = 0; i < IMAGE_SVC_VALUES.length; i++) if (IMAGE_SVC_VALUES[i].equals(curImg)) imgSel = i;
        imageServiceSpin = makeSpinner(imgLabels, imgSel);
        panel.addView(fieldBox(t("imageServiceLabel"), imageServiceSpin));

        imageModelIn = makeInput(DEFAULT_IMAGE_MODEL, false);
        imageModelIn.setText(store.settings.optString("imageModel", DEFAULT_IMAGE_MODEL));
        panel.addView(fieldBox(t("imageModelLabel"), imageModelIn));

        videoModelIn = makeInput(DEFAULT_VIDEO_MODEL, false);
        videoModelIn.setText(store.settings.optString("videoModel", DEFAULT_VIDEO_MODEL));
        LinearLayout videoBox = fieldBox(t("videoModelLabel"), videoModelIn);
        TextView videoNote = textView(t("videoModelNote"), 11, C_MUTED, false);
        videoNote.setPadding(dp(2), dp(4), 0, 0);
        videoBox.addView(videoNote);
        panel.addView(videoBox);

        openRouterKeyIn = makeInput(t("openrouterKeyPlaceholder"), true);
        openRouterKeyIn.setText(store.settings.optString("openrouterKey", ""));
        panel.addView(fieldBox(t("openrouterKeyLabel"), openRouterKeyIn));

        systemPromptIn = makeInput("", false);
        systemPromptIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        systemPromptIn.setMinLines(3);
        systemPromptIn.setGravity(Gravity.TOP);
        String sp = store.settings.optString("systemPrompt", "");
        systemPromptIn.setText(sp.isEmpty() ? t("defaultPrompt") : sp);
        panel.addView(fieldBox(t("systemPromptLabel"), systemPromptIn));

        // Update row
        LinearLayout updateRow = new LinearLayout(this);
        updateRow.setOrientation(LinearLayout.HORIZONTAL);
        updateRow.setGravity(Gravity.CENTER_VERTICAL);
        updateRow.setPadding(0, dp(10), 0, dp(6));
        TextView ver = textView(t("appVersion") + " " + UpdateManager.appVersion(this), 13, C_MUTED, false);
        updateRow.addView(ver, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        checkUpdateBtn = chipBtn(t("checkUpdate"), C_TEXT, C_PANEL2, C_BORDER, 12);
        checkUpdateBtn.setOnClickListener(v -> checkForUpdate(true));
        updateRow.addView(checkUpdateBtn);
        panel.addView(updateRow);

        // Actions
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(8), 0, 0);
        TextView save = chipBtn(t("save"), Color.WHITE, C_ACCENT, C_ACCENT, 14);
        save.setPadding(dp(18), dp(10), dp(18), dp(10));
        save.setOnClickListener(v -> applySettingsForm());
        actions.addView(save, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 8, 0));
        TextView clear = chipBtn(t("clearConn"), C_MUTED, C_PANEL2, C_BORDER, 14);
        clear.setPadding(dp(18), dp(10), dp(18), dp(10));
        clear.setOnClickListener(v -> {
            JSONObject d2 = Store.defaultSettings();
            try {
                d2.put("language", store.settings.optString("language", "system"));
                d2.put("accessibility", "");
            } catch (Exception ignored) { }
            store.settings = d2;
            store.saveSettings();
            d.dismiss();
            applyLanguage();
            renderHeader();
            builderAfterClear();
            setNote(t("modelsSet", "m", t("demoMode")));
        });
        actions.addView(clear);
        panel.addView(actions);

        presetSpin.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                String next = PRESET_VALUES[position];
                if (!PROVIDERS.containsKey(next)) return;
                if (next.equals(formProvider)) return;
                saveKeyFor(formProvider, apiKeyIn.getText().toString().trim());
                formProvider = next;
                baseUrlIn.setText(PRESETS.get(next)[0]);
                modelIn.setText(PRESETS.get(next)[1]);
                JSONObject keys = store.settings.optJSONObject("keys");
                apiKeyIn.setText(keys == null ? "" : keys.optString(next, ""));
                updateKeyHelp();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });

        updateKeyHelp();

        d.setContentView(scroll);
        d.setCanceledOnTouchOutside(true);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            int sw = getResources().getDisplayMetrics().widthPixels;
            int sh = getResources().getDisplayMetrics().heightPixels;
            w.setLayout((int) (sw * 0.94), (int) (sh * 0.86));
        }
    }

    private void builderAfterClear() {
        renderBuildBtn();
        renderMessages();
    }

    private void saveKeyFor(String provider, String key) {
        try {
            JSONObject keys = store.settings.optJSONObject("keys");
            if (keys == null) keys = new JSONObject();
            keys.put(provider, key);
            store.settings.put("keys", keys);
        } catch (Exception ignored) { }
    }

    private void updateKeyHelp() {
        if (keyHelpView == null) return;
        String[] p = PROVIDERS.get(formProvider);
        if (p != null && !p[2].isEmpty()) {
            keyHelpView.setVisibility(View.VISIBLE);
            final String url = p[2];
            keyHelpView.setText(t("getKey") + " — " + p[0]);
            keyHelpView.setOnClickListener(v -> openUrl(url));
        } else {
            keyHelpView.setVisibility(View.GONE);
            keyHelpView.setOnClickListener(null);
        }
    }

    private void applySettingsForm() {
        String promptInput = systemPromptIn.getText().toString().trim();
        boolean isDefaultPrompt = promptInput.isEmpty();
        if (!isDefaultPrompt) {
            for (String l : I18n.LANGS) {
                if (promptInput.equals(I18n.t(l, "defaultPrompt"))) {
                    isDefaultPrompt = true;
                    break;
                }
            }
        }
        String key = apiKeyIn.getText().toString().trim();
        saveKeyFor(formProvider, key);
        try {
            JSONObject s = store.settings;
            s.put("provider", formProvider);
            s.put("baseUrl", baseUrlIn.getText().toString().trim());
            s.put("model", modelIn.getText().toString().trim());
            s.put("apiKey", key);
            s.put("systemPrompt", isDefaultPrompt ? "" : promptInput);
            s.put("language", langValues[Math.max(0, languageSpin.getSelectedItemPosition())]);
            s.put("imageService", IMAGE_SVC_VALUES[Math.max(0, imageServiceSpin.getSelectedItemPosition())]);
            String im = imageModelIn.getText().toString().trim();
            s.put("imageModel", im.isEmpty() ? DEFAULT_IMAGE_MODEL : im);
            String vm = videoModelIn.getText().toString().trim();
            s.put("videoModel", vm.isEmpty() ? DEFAULT_VIDEO_MODEL : vm);
            s.put("openrouterKey", openRouterKeyIn.getText().toString().trim());
        } catch (Exception ignored) { }
        store.saveSettings();
        if (settingsDialog != null) settingsDialog.dismiss();
        applyLanguage();
        renderHeader();
        renderMessages();
        updateBarState();
    }

    private void updateBarState() {
        if (latestUpdate != null && updateBar.getVisibility() == View.VISIBLE) {
            updateText.setText(t("updateAvailable", "v", latestUpdate.version));
            updateNowBtn.setText(t("updateNow"));
            updateLaterBtn.setText(t("updateLater"));
        }
    }

    /* =====================================================================
     *  Model picker
     * ===================================================================== */

    private void openModelSheet() {
        if (modelDialog != null && modelDialog.isShowing()) modelDialog.dismiss();
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        modelDialog = d;

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(round(C_PANEL, 20, C_BORDER, true));
        panel.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(textView(t("modelsTitle"), 18, C_TEXT, true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = chipBtn("✕", C_MUTED, C_PANEL2, C_BORDER, 13);
        close.setOnClickListener(v -> d.dismiss());
        head.addView(close);
        panel.addView(head);

        TextView note = textView(t("modelsNote"), 12, C_MUTED, false);
        note.setPadding(0, dp(6), 0, dp(8));
        panel.addView(note);

        ScrollView scroll = new ScrollView(this);
        modelListBox = new LinearLayout(this);
        modelListBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(modelListBox, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        d.setContentView(panel);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            int sw = getResources().getDisplayMetrics().widthPixels;
            int sh = getResources().getDisplayMetrics().heightPixels;
            w.setLayout((int) (sw * 0.94), (int) (sh * 0.8));
        }
        renderModelSheet();
        closeSidebar();
        if (!freeModelsLoading && freeModels.isEmpty()) loadFreeModels();
    }

    private void loadFreeModels() {
        if (freeModelsLoading) return;
        freeModelsLoading = true;
        pool.execute(() -> {
            try {
                Api.Res res = Api.request("GET", OPENROUTER_BASE + "/models", "", null);
                if (res.status >= 200 && res.status < 400) {
                    JSONObject data = Api.parseJson(res.text);
                    JSONArray arr = data == null ? null : data.optJSONArray("data");
                    List<String[]> free = new ArrayList<>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length() && free.size() < 25; i++) {
                            JSONObject m = arr.optJSONObject(i);
                            if (m == null) continue;
                            String id = m.optString("id", "");
                            if (id.isEmpty()) continue;
                            JSONObject p = m.optJSONObject("pricing");
                            boolean zero = false;
                            if (p != null) {
                                try {
                                    zero = p.optDouble("prompt", 1) == 0 && p.optDouble("completion", 1) == 0;
                                } catch (Exception ignored) { }
                            }
                            if (!zero && !id.endsWith(":free")) continue;
                            free.add(new String[]{id, m.optString("name", id)});
                        }
                    }
                    if (!free.isEmpty()) {
                        synchronized (freeModels) {
                            freeModels.clear();
                            freeModels.addAll(free);
                        }
                    }
                }
            } catch (Exception ignored) { }
            freeModelsLoading = false;
            runOnUiThread(() -> {
                if (modelDialog != null && modelDialog.isShowing()) renderModelSheet();
            });
        });
    }

    private void renderModelSheet() {
        if (modelListBox == null) return;
        modelListBox.removeAllViews();
        addGroupHead(modelListBox, "OpenRouter", t("modelsFree"));
        List<String[]> free = new ArrayList<>();
        synchronized (freeModels) {
            free.addAll(freeModels);
        }
        if (free.isEmpty()) {
            TextView load = textView(t("modelsLoading"), 12, C_MUTED, false);
            load.setPadding(dp(6), dp(6), dp(6), dp(6));
            modelListBox.addView(load);
            for (String[] m : FALLBACK_FREE) addModelItem("openrouter", m[0], m[1], "free");
        } else {
            for (String[] m : free) addModelItem("openrouter", m[0], m[1], "free");
        }
        String[][] groups = {{"gemini", "key"}, {"groq", "key"}, {"pollinations", "nokey"}};
        for (String[] g : groups) {
            String pid = g[0];
            String badge = g[1];
            addGroupHead(modelListBox, PROVIDERS.get(pid)[0],
                    "key".equals(badge) ? t("modelsKeyBadge") : t("modelsNoKey"));
            String[][] models = STATIC_MODELS.get(pid);
            if (models != null) for (String[] m : models) addModelItem(pid, m[0], m[1], badge);
        }
        addGroupHead(modelListBox, t("modelsCustom"), t("modelsCustomDesc"));
        addModelItem("__custom__", store.settings.optString("model", ""), t("modelsCustom"), "");
    }

    private void addGroupHead(LinearLayout parent, String title, String badge) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(12), dp(4), dp(6));
        row.addView(textView(title, 13, C_TEXT, true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (badge != null && !badge.isEmpty()) {
            row.addView(textView(badge, 11, C_ACCENT, false));
        }
        parent.addView(row);
    }

    private void addModelItem(final String provider, final String id, final String name, final String badge) {
        boolean active = provider.equals("__custom__")
                ? false
                : (currentProvider().equals(provider) && store.settings.optString("model", "").equals(id));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(active ? 0xFF1E1C3A : C_PANEL2, 12, active ? C_ACCENT : C_BORDER, true));
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        row.setClickable(true);
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.addView(textView(name == null || name.isEmpty() ? id : name, 14, C_TEXT, true));
        if (id != null && !id.isEmpty()) main.addView(textView(id, 11, C_MUTED, false));
        row.addView(main, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if ("free".equals(badge)) row.addView(textView(t("modelsFree"), 11, C_GREEN, false));
        else if ("key".equals(badge)) row.addView(textView(t("modelsKeyBadge"), 11, C_MUTED, false));
        else if ("nokey".equals(badge)) row.addView(textView(t("modelsNoKey"), 11, C_MUTED, false));
        if (active) {
            TextView chk = textView("✓", 14, C_ACCENT, true);
            chk.setPadding(dp(6), 0, 0, 0);
            row.addView(chk);
        }
        row.setOnClickListener(v -> {
            if ("__custom__".equals(provider)) {
                if (modelDialog != null) modelDialog.dismiss();
                openSettings(null, null);
                return;
            }
            selectModel(provider, id);
        });
        modelListBox.addView(row, lpM(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 5));
    }

    private void selectModel(String provider, String modelId) {
        if (!PROVIDERS.containsKey(provider)) return;
        JSONObject keys = store.settings.optJSONObject("keys");
        String key = keys == null ? "" : keys.optString(provider, "");
        if (!"pollinations".equals(provider) && key.isEmpty()) {
            if (modelDialog != null) modelDialog.dismiss();
            openSettings(provider, modelId);
            setNote(t("modelsNeedKey", "p", PROVIDERS.get(provider)[0]));
            return;
        }
        try {
            store.settings.put("provider", provider);
            store.settings.put("baseUrl", PROVIDERS.get(provider)[1]);
            store.settings.put("model", modelId);
            store.settings.put("apiKey", key);
        } catch (Exception ignored) { }
        store.saveSettings();
        renderHeader();
        if (modelDialog != null) modelDialog.dismiss();
        setNote(t("modelsSet", "m", modelId));
    }

    /* =====================================================================
     *  Activity results
     * ===================================================================== */

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VOICE_REQUEST) {
            handleVoiceResult(resultCode, data);
            return;
        }
        if (requestCode == FILE_CHOOSER_REQUEST) {
            if (resultCode == RESULT_OK && data != null) handlePickedMedia(data);
        }
    }
}
