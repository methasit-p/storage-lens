package com.claude.storagelens;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;

/** Colours, formatting and small view builders. The UI is built in code, no XML layouts. */
final class Ui {
    private Ui() {}

    static final int BG = 0xFF0F1419;
    static final int CARD = 0xFF19212A;
    static final int CARD2 = 0xFF222C37;
    static final int TEXT = 0xFFE8EEF3;
    static final int SUB = 0xFF8D9BA8;
    static final int ACCENT = 0xFF2BC4B0;
    static final int DANGER = 0xFFFF5C5C;
    static final int SELECTED = 0xFF1D3B44;
    static final int TRACK = 0xFF2A3540;
    static final int DIVIDER = 0xFF1C242D;

    // ---- file categories ----
    static final byte CAT_VIDEO = 0, CAT_IMAGE = 1, CAT_AUDIO = 2, CAT_DOC = 3, CAT_APK = 4, CAT_ARCHIVE = 5, CAT_OTHER = 6;
    static final int CAT_COUNT = 7;
    static final String[] CAT_NAME = {"Videos", "Images", "Audio", "Documents", "APKs", "Archives", "Other"};
    static final String[] CAT_EMOJI = {"🎬", "🖼️", "🎵", "📄", "📦", "🗜️", "📃"};
    static final int[] CAT_COLOR = {0xFFFF6B8A, 0xFF5AA9FF, 0xFFB98CFF, 0xFFF5C451, 0xFF7BD88F, 0xFFFF9F43, 0xFF8D9BA8};

    private static final HashMap<String, Byte> EXT = new HashMap<>();

    static {
        put(CAT_VIDEO, "mp4", "mkv", "avi", "mov", "3gp", "webm", "m4v", "ts", "flv", "wmv", "mpg", "mpeg");
        put(CAT_IMAGE, "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng", "raw", "svg", "tif", "tiff");
        put(CAT_AUDIO, "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "amr", "wma", "mid", "midi");
        put(CAT_DOC, "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "odt", "ods", "odp", "csv", "epub", "rtf", "md", "json", "xml", "html", "htm");
        put(CAT_APK, "apk", "xapk", "apks", "apkm", "aab");
        put(CAT_ARCHIVE, "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "obb", "iso");
    }

    private static void put(byte cat, String... exts) {
        for (String e : exts) EXT.put(e, cat);
    }

    static byte category(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return CAT_OTHER;
        Byte c = EXT.get(name.substring(dot + 1).toLowerCase(Locale.ROOT));
        return c == null ? CAT_OTHER : c;
    }

    // ---- formatting ----
    /** Uses 1000-based units, the same as Android's own Settings > Storage screen. */
    static String size(long b) {
        if (b < 1000) return b + " B";
        String[] u = {"KB", "MB", "GB", "TB"};
        double v = b;
        int i = -1;
        do {
            v /= 1000;
            i++;
        } while (v >= 1000 && i < u.length - 1);
        String num = v >= 100 ? String.format(Locale.US, "%.0f", v)
                : v >= 10 ? String.format(Locale.US, "%.1f", v)
                : String.format(Locale.US, "%.2f", v);
        return num + " " + u[i];
    }

    static String count(long n) {
        return NumberFormat.getIntegerInstance().format(n);
    }

    static String pct(float frac) {
        float p = frac * 100f;
        if (p <= 0f) return "0%";
        if (p < 0.1f) return "<0.1%";
        return String.format(Locale.US, p >= 10 ? "%.0f%%" : "%.1f%%", p);
    }

    private static SimpleDateFormat dateFmt;

    static String date(long t) {
        if (t <= 0) return "";
        if (dateFmt == null) dateFmt = new SimpleDateFormat("d MMM yyyy", Locale.getDefault());
        return dateFmt.format(new Date(t));
    }

    /** Path of a node shown as "Internal storage/DCIM/Camera". */
    static String where(MainActivity a, Node n) {
        if (n == null) return "";
        Node top = Tree.top(n);
        String label = a.volumes.get(a.volume)[0];
        String p = n.path();
        return label + p.substring(Math.min(top.name.length(), p.length()));
    }

    // ---- views ----
    static float density = 1f;

    static int dp(float v) {
        return Math.round(v * density);
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    static TextView button(Context c, String label, boolean primary) {
        TextView b = text(c, label, 14, primary ? BG : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        b.setSingleLine(true);
        b.setClickable(true);
        b.setFocusable(true);
        style(b, primary);
        return b;
    }

    static void style(TextView b, boolean primary) {
        b.setTextColor(primary ? BG : TEXT);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
                rounded(primary ? ACCENT : CARD2, 18), null));
    }

    static void enable(TextView b, boolean on) {
        b.setEnabled(on);
        b.setAlpha(on ? 1f : 0.4f);
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rounded(CARD, 16));
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        return l;
    }

    static LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12), dp(8), dp(12), dp(4));
        return lp;
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    static LinearLayout.LayoutParams withMargins(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static ListView list(Context c) {
        ListView lv = new ListView(c);
        lv.setDivider(new ColorDrawable(DIVIDER));
        lv.setDividerHeight(1);
        lv.setClipToPadding(false);
        lv.setPadding(0, 0, 0, dp(8));
        lv.setFastScrollEnabled(true);
        return lv;
    }

    static TextView emptyText(Context c) {
        TextView t = text(c, "", 15, SUB, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(32), dp(32), dp(32), dp(32));
        return t;
    }

    /** One list row: icon, name, sub line, size bar, and size/percent on the right. */
    static final class Row {
        LinearLayout root;
        TextView icon;
        ImageView img;
        TextView name, sub, size, right2;
        BarView bar;
    }

    static Row row(Context c, boolean image) {
        Row r = new Row();
        LinearLayout root = hbox(c);
        root.setPadding(dp(14), dp(10), dp(14), dp(10));
        if (image) {
            r.img = new ImageView(c);
            root.addView(r.img, new LinearLayout.LayoutParams(dp(40), dp(40)));
        } else {
            r.icon = text(c, "", 22, TEXT, false);
            r.icon.setGravity(Gravity.CENTER);
            root.addView(r.icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
        }
        LinearLayout mid = vbox(c);
        r.name = text(c, "", 15, TEXT, false);
        r.name.setSingleLine(true);
        r.name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        r.sub = text(c, "", 12, SUB, false);
        r.sub.setSingleLine(true);
        r.sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        r.bar = new BarView(c);
        mid.addView(r.name, fill());
        mid.addView(r.sub, fill());
        mid.addView(r.bar, withMargins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5)), 0, 6, 0, 0));
        root.addView(mid, withMargins(weight(), 12, 0, 10, 0));
        LinearLayout right = vbox(c);
        right.setGravity(Gravity.END);
        r.size = text(c, "", 15, TEXT, true);
        r.right2 = text(c, "", 12, SUB, false);
        right.addView(r.size, wrap());
        right.addView(r.right2, wrap());
        root.addView(right, wrap());
        root.setTag(r);
        r.root = root;
        return r;
    }
}
