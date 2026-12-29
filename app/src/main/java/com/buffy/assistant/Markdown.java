package com.buffy.assistant;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns Markdown into native text styles and code blocks. */
public final class Markdown {

    public static class Block {
        public boolean isCode;
        public String lang;
        public String code;
        public CharSequence text;
    }

    private static final Pattern FENCE = Pattern.compile("```([^\\n`]*)\\n?([\\s\\S]*?)```");

    private Markdown() { }

    public static List<Block> parse(String raw, int textColor, int codeColor, int codeBg, int accent) {
        List<Block> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        String text = raw.replace("\r\n", "\n");
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf("```", idx)) != -1) {
            count++;
            idx += 3;
        }
        if (count % 2 == 1) text += "\n```";

        Matcher m = FENCE.matcher(text);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) addText(out, text.substring(last, m.start()), textColor, codeColor, codeBg, accent);
            Block b = new Block();
            b.isCode = true;
            b.lang = m.group(1) == null ? "" : m.group(1).trim();
            String code = m.group(2) == null ? "" : m.group(2);
            if (code.endsWith("\n")) code = code.substring(0, code.length() - 1);
            b.code = code;
            out.add(b);
            last = m.end();
        }
        if (last < text.length()) addText(out, text.substring(last), textColor, codeColor, codeBg, accent);
        return out;
    }

    private static void addText(List<Block> out, String chunk, int textColor, int codeColor, int codeBg, int accent) {
        if (chunk.trim().isEmpty()) return;
        Block b = new Block();
        b.isCode = false;
        b.text = renderText(chunk, textColor, codeColor, codeBg, accent);
        out.add(b);
    }

    private static SpannableStringBuilder renderText(String chunk, int textColor, int codeColor, int codeBg, int accent) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        String[] lines = chunk.split("\n", -1);
        boolean first = true;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            if (!first) sb.append("\n");
            first = false;
            int h = headingLevel(line);
            if (h > 0) {
                String body = line.substring(h + 1).trim();
                int start = sb.length();
                appendInline(sb, body, codeColor, codeBg, accent);
                int end = sb.length();
                float size = h == 1 ? 1.45f : h == 2 ? 1.28f : 1.14f;
                sb.setSpan(new RelativeSizeSpan(size), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            if (line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ")) {
                sb.append("• ");
                appendInline(sb, line.substring(2).trim(), codeColor, codeBg, accent);
                continue;
            }
            appendInline(sb, line, codeColor, codeBg, accent);
        }
        return sb;
    }

    private static int headingLevel(String line) {
        int n = 0;
        while (n < line.length() && n < 3 && line.charAt(n) == '#') n++;
        if (n > 0 && n < line.length() && line.charAt(n) == ' ') return n;
        return 0;
    }

    private static void appendInline(SpannableStringBuilder out, String s, int codeColor, int codeBg, int accent) {
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '`') {
                int e = s.indexOf('`', i + 1);
                if (e > i + 1) {
                    int start = out.length();
                    out.append(s, i + 1, e);
                    int end = out.length();
                    out.setSpan(new TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(codeColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(codeBg), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = e + 1;
                    continue;
                }
            }
            if (c == '*' && i + 1 < n && s.charAt(i + 1) == '*') {
                int e = s.indexOf("**", i + 2);
                if (e > i + 2) {
                    int start = out.length();
                    appendInline(out, s.substring(i + 2, e), codeColor, codeBg, accent);
                    int end = out.length();
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = e + 2;
                    continue;
                }
            }
            if (c == '~' && i + 1 < n && s.charAt(i + 1) == '~') {
                int e = s.indexOf("~~", i + 2);
                if (e > i + 2) {
                    int start = out.length();
                    out.append(s, i + 2, e);
                    int end = out.length();
                    out.setSpan(new StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = e + 2;
                    continue;
                }
            }
            if (c == '*' && i + 1 < n && s.charAt(i + 1) != ' ' && s.charAt(i + 1) != '*') {
                int e = s.indexOf('*', i + 1);
                if (e > i + 1) {
                    int start = out.length();
                    appendInline(out, s.substring(i + 1, e), codeColor, codeBg, accent);
                    int end = out.length();
                    out.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = e + 1;
                    continue;
                }
            }
            if (c == '[') {
                int close = s.indexOf("](", i + 1);
                if (close > i + 1) {
                    int end = s.indexOf(')', close + 2);
                    if (end > close + 2) {
                        String link = s.substring(close + 2, end).trim();
                        if (link.startsWith("http://") || link.startsWith("https://")) {
                            int start = out.length();
                            out.append(s, i + 1, close);
                            int textEnd = out.length();
                            out.setSpan(new URLSpan(link), start, textEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            out.setSpan(new ForegroundColorSpan(accent), start, textEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            i = end + 1;
                            continue;
                        }
                    }
                }
            }
            out.append(c);
            i++;
        }
    }

    /** Removes Markdown syntax for text-to-speech. */
    public static String plain(String md) {
        if (md == null) return "";
        String s = md.replaceAll("(?s)```.*?```", " ");
        s = s.replaceAll("`([^`]*)`", "$1");
        s = s.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", " ");
        s = s.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        s = s.replaceAll("[*_#>|]", " ");
        s = s.replaceAll("\\s+", " ");
        return s.trim();
    }
}
