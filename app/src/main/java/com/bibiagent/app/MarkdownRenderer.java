package com.bibiagent.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;
import android.text.style.URLSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders assistant Markdown into native Android views (headings, paragraphs,
 * lists, quotes, code blocks, tables and ```video blocks) instead of dumping
 * raw Markdown syntax into a single TextView.
 */
final class MarkdownRenderer {
    interface Listener {
        void onVideo(String bvid);
    }

    private static final Pattern INLINE_MARKDOWN = Pattern.compile(
        "\\*\\*([^*\\n]+)\\*\\*|__([^_\\n]+)__|~~([^~\\n]+)~~|`([^`\\n]+)`"
            + "|\\[([^\\]\\n]*)\\]\\(([^)\\s]+)\\)"
            + "|(?<![A-Za-z0-9])\\*([^*\\n]+)\\*|(?<![A-Za-z0-9])_([^_\\n]+)_(?![A-Za-z0-9])");
    private static final Pattern BVID_PATTERN = Pattern.compile("BV[0-9A-Za-z]{10}");
    private static final Pattern HEADING_PATTERN = Pattern.compile("^\\s{0,3}#{1,6}\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern BULLET_PATTERN = Pattern.compile("^(\\s*)[-*+\u2022]\\s+(.+)$");
    private static final Pattern NUMBERED_PATTERN = Pattern.compile("^(\\s*)\\d+[.)]\\s+(.+)$");
    private static final Pattern QUOTE_PATTERN = Pattern.compile("^\\s*>\\s?(.*)$");

    private final Context context;
    private final Listener listener;

    MarkdownRenderer(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    View render(String text) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        String normalized = (text == null ? "" : text).replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        List<String> paragraph = new ArrayList<>();
        List<String> bulletItems = new ArrayList<>();
        List<String> orderedItems = new ArrayList<>();
        boolean ordered = false;
        List<String> code = null;
        List<String> videoLines = null;

        int i = 0;
        while (i < lines.length) {
            String raw = lines[i];
            String line = raw.replaceAll("[ \\t]+$", "");
            String trimmed = line.trim();
            if (videoLines != null) {
                if (trimmed.startsWith("```")) {
                    addVideoFence(column, videoLines);
                    videoLines = null;
                } else {
                    videoLines.add(raw);
                }
                i += 1;
                continue;
            }
            if (trimmed.startsWith("```")) {
                if (code != null) {
                    addCodeBlock(column, code);
                    code = null;
                } else {
                    addParagraph(column, paragraph);
                    addList(column, bulletItems, orderedItems, ordered);
                    bulletItems = new ArrayList<>();
                    orderedItems = new ArrayList<>();
                    String info = trimmed.length() > 3
                        ? trimmed.substring(3).trim().toLowerCase(Locale.ROOT) : "";
                    if (isVideoFenceLanguage(info)) videoLines = new ArrayList<>();
                    else code = new ArrayList<>();
                }
                i += 1;
                continue;
            }
            if (code != null) {
                code.add(raw);
                i += 1;
                continue;
            }
            if (line.trim().isEmpty()) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                i += 1;
                continue;
            }
            if (isTableStart(lines, i)) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                i = addTable(column, lines, i);
                continue;
            }
            if (isHorizontalRule(line)) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                addHorizontalRule(column);
                i += 1;
                continue;
            }
            Matcher heading = HEADING_PATTERN.matcher(line);
            if (heading.find()) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                addHeading(column, heading.group(1));
                i += 1;
                continue;
            }
            Matcher bullet = BULLET_PATTERN.matcher(line);
            if (bullet.find()) {
                addParagraph(column, paragraph);
                if (!orderedItems.isEmpty()) {
                    addList(column, new ArrayList<>(), orderedItems, true);
                    orderedItems = new ArrayList<>();
                }
                ordered = false;
                bulletItems.add(indentPrefix(bullet.group(1)) + bullet.group(2));
                i += 1;
                continue;
            }
            Matcher numbered = NUMBERED_PATTERN.matcher(line);
            if (numbered.find()) {
                addParagraph(column, paragraph);
                if (!bulletItems.isEmpty()) {
                    addList(column, bulletItems, new ArrayList<>(), false);
                    bulletItems = new ArrayList<>();
                }
                ordered = true;
                orderedItems.add(indentPrefix(numbered.group(1)) + numbered.group(2));
                i += 1;
                continue;
            }
            Matcher quote = QUOTE_PATTERN.matcher(line);
            if (quote.find()) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                addQuote(column, quote.group(1));
                i += 1;
                continue;
            }
            addList(column, bulletItems, orderedItems, ordered);
            bulletItems = new ArrayList<>();
            orderedItems = new ArrayList<>();
            paragraph.add(line);
            i += 1;
        }
        if (videoLines != null) addVideoFence(column, videoLines);
        if (code != null) addCodeBlock(column, code);
        addParagraph(column, paragraph);
        addList(column, bulletItems, orderedItems, ordered);
        return column;
    }

    // ---- ```video blocks -> tappable video links ----

    private static boolean isVideoFenceLanguage(String info) {
        if (info == null) return false;
        String value = info.trim().toLowerCase(Locale.ROOT);
        return value.startsWith("video") || value.startsWith("bvid")
            || value.startsWith("bili") || value.equals("bv");
    }

    private void addVideoFence(LinearLayout column, List<String> lines) {
        List<String> bvids = new ArrayList<>();
        if (lines != null) {
            for (String raw : lines) {
                Matcher matcher = BVID_PATTERN.matcher(raw == null ? "" : raw);
                while (matcher.find()) {
                    String bvid = matcher.group();
                    if (!bvids.contains(bvid)) bvids.add(bvid);
                }
            }
        }
        if (bvids.isEmpty()) {
            if (lines != null && !lines.isEmpty()) addCodeBlock(column, lines);
            return;
        }
        for (final String bvid : bvids) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(2), dp(7), dp(2), dp(7));
            row.setClickable(true);
            row.setFocusable(true);
            row.setContentDescription("视频 " + bvid);

            TextView play = new TextView(context);
            play.setText("\u25B6");
            play.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            play.setTextColor(NativeTheme.TAB_PINK);
            play.setGravity(Gravity.CENTER);
            play.setBackground(NativeTheme.circle(NativeTheme.tabPill(context)));
            row.addView(play, new LinearLayout.LayoutParams(dp(24), dp(24)));

            LinearLayout copy = new LinearLayout(context);
            copy.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, -2, 1f);
            copyLp.leftMargin = dp(9);
            row.addView(copy, copyLp);

            TextView title = new TextView(context);
            title.setText("视频 " + bvid);
            title.setTextColor(NativeTheme.foreground(context));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
            title.setTypeface(NativeTheme.titleTypeface());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            copy.addView(title, new LinearLayout.LayoutParams(-1, -2));

            TextView sub = new TextView(context);
            sub.setText("点击打开视频 AI");
            sub.setTextColor(NativeTheme.TAB_PINK);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            sub.setTypeface(NativeTheme.bodyTypeface());
            sub.setSingleLine(true);
            copy.addView(sub, new LinearLayout.LayoutParams(-1, -2));

            TextView arrow = new TextView(context);
            arrow.setText("\u203A");
            arrow.setTextColor(NativeTheme.tertiary(context));
            arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            arrow.setGravity(Gravity.CENTER);
            row.addView(arrow, new LinearLayout.LayoutParams(dp(18), dp(28)));

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tap(v);
                    if (listener != null) listener.onVideo(bvid);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(3);
            lp.bottomMargin = dp(3);
            column.addView(row, lp);
        }
    }

    // ---- block rendering ----

    private void addParagraph(LinearLayout column, List<String> lines) {
        if (lines.isEmpty()) return;
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < lines.size(); i += 1) {
            if (i > 0) joined.append('\n');
            joined.append(lines.get(i));
        }
        lines.clear();
        TextView view = new TextView(context);
        setRichText(view, joined.toString());
        view.setTextColor(NativeTheme.foreground(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.2f);
        view.setTypeface(NativeTheme.bodyTypeface());
        view.setLineSpacing(dp(3), 1.38f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(3);
        params.bottomMargin = dp(2);
        column.addView(view, params);
    }

    private void addHeading(LinearLayout column, String text) {
        TextView view = new TextView(context);
        setRichText(view, text);
        view.setTextColor(NativeTheme.foreground(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.4f);
        view.setTypeface(NativeTheme.titleTypeface());
        view.setLineSpacing(dp(3), 1.3f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        params.bottomMargin = dp(2);
        column.addView(view, params);
    }

    private void addList(LinearLayout column, List<String> bullets, List<String> numbers, boolean ordered) {
        if (bullets == null || numbers == null) return;
        List<String> items = ordered ? numbers : bullets;
        if (items.isEmpty()) return;
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(-1, -2);
        listParams.topMargin = dp(2);
        listParams.bottomMargin = dp(2);
        listParams.leftMargin = dp(2);
        int counter = 0;
        for (int i = 0; i < items.size(); i += 1) {
            String rawItem = items.get(i) == null ? "" : items.get(i);
            boolean nested = rawItem.startsWith("\u0001");
            String itemText = nested ? rawItem.substring(1) : rawItem;
            counter += 1;
            boolean taskOpen = itemText.startsWith("[ ] ") || itemText.equals("[ ]");
            boolean taskDone = itemText.startsWith("[x] ") || itemText.startsWith("[X] ")
                || itemText.equals("[x]") || itemText.equals("[X]");
            if (taskOpen) itemText = itemText.length() > 4 ? itemText.substring(4) : "";
            else if (taskDone) itemText = itemText.length() > 4 ? itemText.substring(4) : "";
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.TOP);
            TextView marker = new TextView(context);
            String markerText;
            if (taskOpen) markerText = "\u2610";
            else if (taskDone) markerText = "\u2611";
            else if (ordered) markerText = counter + ".";
            else markerText = nested ? "\u25E6" : "\u2022";
            marker.setText(markerText);
            marker.setTextColor(taskDone ? NativeTheme.TAB_PINK : NativeTheme.secondary(context));
            marker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
            marker.setTypeface(NativeTheme.bodyTypeface());
            marker.setPadding(0, dp(1.5f), dp(7), 0);
            row.addView(marker, new LinearLayout.LayoutParams(dp(ordered ? 22 : 15), -2));
            TextView content = new TextView(context);
            setRichText(content, itemText);
            content.setTextColor(NativeTheme.foreground(context));
            content.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.2f);
            content.setTypeface(NativeTheme.bodyTypeface());
            content.setLineSpacing(dp(3), 1.35f);
            row.addView(content, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.topMargin = dp(2);
            if (nested) rowParams.leftMargin = dp(15);
            list.addView(row, rowParams);
        }
        column.addView(list, listParams);
        items.clear();
    }

    private void addCodeBlock(LinearLayout column, List<String> lines) {
        if (lines == null || lines.isEmpty()) return;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < lines.size(); i += 1) {
            if (i > 0) text.append('\n');
            text.append(lines.get(i));
        }
        lines.clear();
        TextView code = new TextView(context);
        code.setText(text.toString());
        code.setTextColor(NativeTheme.secondary(context));
        code.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        code.setTypeface(Typeface.MONOSPACE);
        code.setLineSpacing(dp(1.6f), 1.32f);
        code.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable bg = NativeTheme.rounded(
            NativeTheme.isDark(context) ? 0x14FFFFFF : 0x0A000000, dp(8));
        code.setBackground(bg);
        code.setTextIsSelectable(true);
        code.setHorizontallyScrolling(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(5);
        params.bottomMargin = dp(4);
        column.addView(code, params);
    }

    private void addQuote(LinearLayout column, String text) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        View bar = new View(context);
        bar.setBackgroundColor(NativeTheme.isDark(context) ? 0x55FFFFFF : 0x33000000);
        row.addView(bar, new LinearLayout.LayoutParams(dp(3), -1));
        TextView view = new TextView(context);
        setRichText(view, text);
        view.setTextColor(NativeTheme.secondary(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        view.setTypeface(NativeTheme.bodyTypeface());
        view.setLineSpacing(dp(2.5f), 1.32f);
        view.setPadding(dp(9), dp(1), 0, dp(1));
        row.addView(view, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(4);
        params.bottomMargin = dp(4);
        column.addView(row, params);
    }

    private void addHorizontalRule(LinearLayout column) {
        View rule = new View(context);
        rule.setBackgroundColor(NativeTheme.hairline(context));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f)));
        params.topMargin = dp(8);
        params.bottomMargin = dp(8);
        column.addView(rule, params);
    }

    private static String indentPrefix(String indent) {
        if (indent == null) return "";
        String expanded = indent.replace("\t", "  ");
        return expanded.length() >= 2 ? "\u0001" : "";
    }

    private static boolean isHorizontalRule(String line) {
        String t = line.trim();
        if (t.length() < 3) return false;
        return t.matches("(\\*\\s*){3,}") || t.matches("(-\\s*){3,}") || t.matches("(_\\s*){3,}");
    }

    // ---- GitHub-flavoured Markdown tables ----

    private static boolean isTableStart(String[] lines, int index) {
        if (index + 1 >= lines.length) return false;
        String header = lines[index];
        if (!header.contains("|")) return false;
        String separator = lines[index + 1];
        String t = separator.trim();
        if (t.isEmpty() || !t.contains("-")) return false;
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] cells = t.split("\\|", -1);
        if (cells.length == 0) return false;
        for (String cell : cells) {
            String c = cell.trim();
            if (!c.matches(":?-+:?")) return false;
        }
        return true;
    }

    private static String[] splitTableRow(String line) {
        String t = line.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|") && !t.endsWith("\\|")) t = t.substring(0, t.length() - 1);
        t = t.replace("\\|", "\u0002");
        String[] parts = t.split("\\|", -1);
        for (int i = 0; i < parts.length; i += 1) {
            parts[i] = parts[i].replace("\u0002", "|").trim();
        }
        return parts;
    }

    private static int[] parseTableAligns(String separator, int cols) {
        int[] aligns = new int[cols];
        String t = separator.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] cells = t.split("\\|", -1);
        for (int i = 0; i < cols; i += 1) {
            String c = i < cells.length ? cells[i].trim() : "";
            if (c.startsWith(":") && c.endsWith(":")) aligns[i] = Gravity.CENTER_HORIZONTAL;
            else if (c.endsWith(":")) aligns[i] = Gravity.END;
            else aligns[i] = Gravity.START;
        }
        return aligns;
    }

    private int addTable(LinearLayout column, String[] lines, int start) {
        String[] header = splitTableRow(lines[start]);
        int cols = Math.max(1, header.length);
        int[] aligns = parseTableAligns(lines[start + 1], cols);
        List<String[]> rows = new ArrayList<>();
        int i = start + 2;
        while (i < lines.length) {
            String raw = lines[i];
            String t = raw.trim();
            if (t.isEmpty() || !t.contains("|")) break;
            if (t.startsWith("```") || t.startsWith("#")) break;
            if (isTableStart(lines, i)) break;
            String[] parts = splitTableRow(raw);
            if (parts.length > cols) cols = parts.length;
            rows.add(parts);
            i += 1;
        }
        String[] headerNorm = new String[cols];
        for (int c = 0; c < cols; c += 1) headerNorm[c] = c < header.length ? header[c] : "";
        int[] alignNorm = new int[cols];
        for (int c = 0; c < cols; c += 1) alignNorm[c] = c < aligns.length ? aligns[c] : Gravity.START;
        List<String[]> rowNorm = new ArrayList<>();
        for (String[] parts : rows) {
            String[] norm = new String[cols];
            for (int c = 0; c < cols; c += 1) norm[c] = c < parts.length ? parts[c] : "";
            rowNorm.add(norm);
        }

        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int usable = Math.max(dp(140), screenWidth - dp(64));
        int colWidth = Math.max(dp(88), usable / Math.max(1, cols));
        int tableWidth = colWidth * cols;

        LinearLayout table = new LinearLayout(context);
        table.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable frame = NativeTheme.rounded(
            NativeTheme.isDark(context) ? 0x10FFFFFF : 0x07000000, dp(9));
        frame.setStroke(Math.max(1, dp(0.5f)), NativeTheme.hairline(context));
        table.setBackground(frame);
        table.setClipToOutline(true);

        addTableRow(table, headerNorm, alignNorm, colWidth, true);
        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        table.addView(headerLine, new LinearLayout.LayoutParams(tableWidth, Math.max(1, dp(0.5f))));
        for (int r = 0; r < rowNorm.size(); r += 1) {
            if (r > 0) {
                View line = new View(context);
                line.setBackgroundColor(NativeTheme.hairline(context));
                table.addView(line, new LinearLayout.LayoutParams(tableWidth, Math.max(1, dp(0.4f))));
            }
            addTableRow(table, rowNorm.get(r), alignNorm, colWidth, false);
        }

        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.addView(table, new HorizontalScrollView.LayoutParams(-2, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(5);
        params.bottomMargin = dp(5);
        column.addView(scroll, params);
        return i;
    }

    private void addTableRow(LinearLayout table, String[] cells, int[] aligns, int colWidth, boolean header) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        if (header) {
            row.setBackgroundColor(NativeTheme.isDark(context) ? 0x14FFFFFF : 0x0A000000);
        }
        for (int c = 0; c < cells.length; c += 1) {
            TextView cell = new TextView(context);
            setRichText(cell, cells[c] == null ? "" : cells[c]);
            cell.setTextColor(header ? NativeTheme.foreground(context) : NativeTheme.secondary(context));
            cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, header ? 12f : 12.4f);
            cell.setTypeface(header ? NativeTheme.titleTypeface() : NativeTheme.bodyTypeface());
            cell.setLineSpacing(dp(2), 1.3f);
            cell.setPadding(dp(9), dp(7), dp(9), dp(7));
            int align = c < aligns.length ? aligns[c] : Gravity.START;
            cell.setGravity(Gravity.TOP | align);
            row.addView(cell, new LinearLayout.LayoutParams(colWidth, -2));
        }
        table.addView(row, new LinearLayout.LayoutParams(-2, -2));
    }

    // ---- inline markdown ----

    private CharSequence inline(String source) {
        String text = source == null ? "" : source;
        SpannableStringBuilder out = new SpannableStringBuilder();
        Matcher matcher = INLINE_MARKDOWN.matcher(text);
        int last = 0;
        while (matcher.find()) {
            out.append(text, last, matcher.start());
            if (matcher.group(1) != null || matcher.group(2) != null) {
                String value = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
                int start = out.length();
                out.append(value);
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (matcher.group(3) != null) {
                int start = out.length();
                out.append(matcher.group(3));
                out.setSpan(new StrikethroughSpan(), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (matcher.group(4) != null) {
                int start = out.length();
                out.append(matcher.group(4));
                out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(NativeTheme.TAB_PINK), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (matcher.group(5) != null) {
                String label = matcher.group(5);
                String url = matcher.group(6) == null ? "" : matcher.group(6);
                int start = out.length();
                out.append(label.isEmpty() ? url : label);
                if (!url.isEmpty()) {
                    out.setSpan(new URLSpan(url), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    out.setSpan(new UnderlineSpan(), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                out.setSpan(new ForegroundColorSpan(NativeTheme.TAB_PINK), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new StyleSpan(Typeface.NORMAL), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (matcher.group(7) != null || matcher.group(8) != null) {
                String value = matcher.group(7) != null ? matcher.group(7) : matcher.group(8);
                int start = out.length();
                out.append(value);
                out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = matcher.end();
        }
        out.append(text, last, text.length());
        return out;
    }

    private void setRichText(TextView view, String text) {
        CharSequence value = inline(text);
        view.setText(value);
        boolean hasLink = false;
        CharSequence raw = view.getText();
        if (raw instanceof Spanned) {
            URLSpan[] links = ((Spanned) raw).getSpans(0, raw.length(), URLSpan.class);
            hasLink = links != null && links.length > 0;
        }
        if (hasLink) {
            view.setTextIsSelectable(false);
            view.setMovementMethod(LinkMovementMethod.getInstance());
            view.setHighlightColor(0x00000000);
        } else {
            view.setMovementMethod(null);
            view.setTextIsSelectable(true);
        }
    }

    private int dp(float value) {
        return NativeTheme.dp(context, value);
    }
}
