package com.claude.storagelens;

import android.app.AlertDialog;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.FileInputStream;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;

/**
 * Finds files with identical contents. Files are first grouped by size, then by a quick
 * fingerprint of their start and end, and finally by an MD5 hash of the whole file.
 */
final class DupPage extends Page {
    private static final long[] MIN_SIZES = {1, 10_000, 100_000, 1_000_000, 10_000_000};
    private static final String[] MIN_LABELS = {"Any size", "10 KB", "100 KB", "1 MB", "10 MB"};
    private static final int QUICK = 16 * 1024;

    static final class Group {
        final long size;
        final ArrayList<Node> files;

        Group(long size, ArrayList<Node> files) {
            this.size = size;
            this.files = files;
        }

        long wasted() {
            return size * (files.size() - 1);
        }
    }

    interface Msg {
        void post(String text);
    }

    static final class Job {
        volatile boolean cancelled;
    }

    private LinearLayout view;
    private TextView summary, findBtn, minBtn, emptyText;
    private LinearLayout helpers;
    private ListView list;
    private SelectionBar selBar;
    private BaseAdapter adapter;

    private int minIdx = 2;
    private ArrayList<Group> groups; // null until a search has finished
    private final ArrayList<Object> rows = new ArrayList<>();
    private final LinkedHashSet<Node> sel = new LinkedHashSet<>();
    private Job job;
    private boolean pendingFind;
    private String progress = "";

    DupPage(MainActivity a) {
        super(a);
    }

    @Override
    View view() {
        if (view != null) return view;
        view = Ui.vbox(a);

        LinearLayout card = Ui.card(a);
        summary = Ui.text(a, "", 14, Ui.TEXT, false);
        card.addView(summary, Ui.fill());
        LinearLayout btns = Ui.hbox(a);
        minBtn = Ui.button(a, "", false);
        minBtn.setOnClickListener(v -> chooseMin());
        btns.addView(minBtn, Ui.wrap());
        View spacer = new View(a);
        // Height 0: a bare View with WRAP_CONTENT would grow to fill the whole screen.
        btns.addView(spacer, new LinearLayout.LayoutParams(0, 0, 1f));
        findBtn = Ui.button(a, "Find duplicates", true);
        findBtn.setOnClickListener(v -> find());
        btns.addView(findBtn, Ui.wrap());
        card.addView(btns, Ui.withMargins(Ui.fill(), 0, 10, 0, 0));
        view.addView(card, Ui.cardLp());

        helpers = Ui.hbox(a);
        helpers.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
        TextView keepNew = Ui.button(a, "Keep newest", false);
        keepNew.setTextSize(13);
        keepNew.setOnClickListener(v -> autoSelect(true));
        TextView keepOld = Ui.button(a, "Keep oldest", false);
        keepOld.setTextSize(13);
        keepOld.setOnClickListener(v -> autoSelect(false));
        TextView clear = Ui.button(a, "Clear", false);
        clear.setTextSize(13);
        clear.setOnClickListener(v -> {
            sel.clear();
            refresh();
        });
        helpers.addView(keepNew, Ui.withMargins(Ui.wrap(), 4, 0, 4, 0));
        helpers.addView(keepOld, Ui.withMargins(Ui.wrap(), 4, 0, 4, 0));
        helpers.addView(clear, Ui.withMargins(Ui.wrap(), 4, 0, 4, 0));
        view.addView(helpers, Ui.fill());

        FrameLayout wrap = new FrameLayout(a);
        list = Ui.list(a);
        emptyText = Ui.emptyText(a);
        wrap.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wrap.addView(emptyText, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        view.addView(wrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        selBar = new SelectionBar(a,
                () -> {
                    sel.clear();
                    refresh();
                },
                this::deleteSelected);
        view.addView(selBar, Ui.fill());

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int i) {
                return rows.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public int getViewTypeCount() {
                return 2;
            }

            @Override
            public int getItemViewType(int pos) {
                return rows.get(pos) instanceof Group ? 0 : 1;
            }

            @Override
            public boolean isEnabled(int pos) {
                return !(rows.get(pos) instanceof Group);
            }

            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                Object o = rows.get(pos);
                if (o instanceof Group) {
                    Group g = (Group) o;
                    TextView[] h = cv == null ? null : (TextView[]) cv.getTag();
                    if (h == null) {
                        LinearLayout box = Ui.hbox(a);
                        box.setBackgroundColor(Ui.CARD2);
                        box.setPadding(Ui.dp(14), Ui.dp(9), Ui.dp(14), Ui.dp(9));
                        TextView left = Ui.text(a, "", 13, Ui.TEXT, true);
                        TextView right = Ui.text(a, "", 13, Ui.ACCENT, true);
                        right.setGravity(Gravity.END);
                        box.addView(left, Ui.weight());
                        box.addView(right, Ui.wrap());
                        h = new TextView[]{left, right};
                        box.setTag(h);
                        cv = box;
                    }
                    h[0].setText("📑 " + g.files.size() + " copies · " + Ui.size(g.size) + " each");
                    h[1].setText(Ui.size(g.wasted()) + " extra");
                    return cv;
                }
                Node n = (Node) o;
                Ui.Row r = cv == null ? Ui.row(a, false) : (Ui.Row) cv.getTag();
                boolean s = sel.contains(n);
                r.icon.setText(s ? "✅" : "⬜");
                r.name.setText(Ui.CAT_EMOJI[n.cat] + " " + n.name);
                r.sub.setText(Ui.where(a, n.parent));
                r.size.setText(Ui.date(n.modified));
                r.size.setTextSize(12);
                r.right2.setText(s ? "will delete" : "keep");
                r.right2.setTextColor(s ? Ui.DANGER : Ui.SUB);
                r.bar.setVisibility(View.GONE);
                r.root.setBackgroundColor(s ? Ui.SELECTED : 0);
                return r.root;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            Object o = rows.get(pos);
            if (o instanceof Node) {
                Node n = (Node) o;
                if (!sel.remove(n)) sel.add(n);
                adapter.notifyDataSetChanged();
                selBar.update(sel);
            }
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            Object o = rows.get(pos);
            if (o instanceof Node) Actions.fileMenu(a, (Node) o, true);
            return true;
        });
        return view;
    }

    private void chooseMin() {
        new AlertDialog.Builder(a)
                .setTitle("Only check files bigger than")
                .setItems(MIN_LABELS, (d, which) -> {
                    minIdx = which;
                    refresh();
                })
                .show();
    }

    private void find() {
        if (job != null) { // acts as Cancel
            job.cancelled = true;
            job = null;
            progress = "";
            refresh();
            return;
        }
        if (a.root == null) {
            pendingFind = true;
            if (!a.scanning) a.startScan();
            refresh();
            return;
        }
        final ArrayList<Node> cand = new ArrayList<>();
        Tree.collectFiles(a.root, MIN_SIZES[minIdx], cand);
        final Job j = new Job();
        job = j;
        groups = null;
        rows.clear();
        sel.clear();
        progress = "Starting…";
        refresh();
        new Thread(() -> {
            final ArrayList<Group> res = findDups(cand, j, text -> a.main.post(() -> {
                if (job != j) return;
                progress = text;
                if (view != null) summary.setText(text);
            }));
            a.main.post(() -> {
                if (job != j) return;
                job = null;
                progress = "";
                if (res != null) groups = res;
                rebuildRows();
                refresh();
                list.setSelection(0);
            });
        }, "dups").start();
    }

    private static void addTo(HashMap<String, ArrayList<Node>> m, String key, Node n) {
        ArrayList<Node> l = m.get(key);
        if (l == null) {
            l = new ArrayList<>(2);
            m.put(key, l);
        }
        l.add(n);
    }

    private static ArrayList<Group> findDups(ArrayList<Node> cand, Job j, Msg msg) {
        // 1) same size
        HashMap<Long, ArrayList<Node>> bySize = new HashMap<>();
        for (Node n : cand) {
            ArrayList<Node> l = bySize.get(n.size);
            if (l == null) {
                l = new ArrayList<>(2);
                bySize.put(n.size, l);
            }
            l.add(n);
        }
        ArrayList<ArrayList<Node>> sameSize = new ArrayList<>();
        int total = 0;
        for (ArrayList<Node> l : bySize.values()) {
            if (l.size() > 1) {
                sameSize.add(l);
                total += l.size();
            }
        }
        byte[] buf = new byte[256 * 1024];
        long last = 0;

        // 2) same start + end
        ArrayList<ArrayList<Node>> sameQuick = new ArrayList<>();
        int done = 0;
        for (ArrayList<Node> l : sameSize) {
            HashMap<String, ArrayList<Node>> m = new HashMap<>();
            for (Node n : l) {
                if (j.cancelled) return null;
                String h = quickHash(n, buf);
                if (h != null) addTo(m, h, n);
                done++;
                long now = SystemClock.uptimeMillis();
                if (now - last > 150) {
                    last = now;
                    msg.post("Step 1 of 2 · Quick check: " + Ui.count(done) + " of " + Ui.count(total) + " files");
                }
            }
            for (ArrayList<Node> g : m.values()) if (g.size() > 1) sameQuick.add(g);
        }

        // 3) same full content
        long fullTotal = 0;
        for (ArrayList<Node> g : sameQuick) {
            long sz = g.get(0).size;
            if (sz > 2L * QUICK) fullTotal += sz * g.size();
        }
        long fullDone = 0;
        ArrayList<Group> out = new ArrayList<>();
        for (ArrayList<Node> l : sameQuick) {
            long sz = l.get(0).size;
            if (sz <= 2L * QUICK) { // the quick check already read the whole file
                out.add(new Group(sz, l));
                continue;
            }
            HashMap<String, ArrayList<Node>> m = new HashMap<>();
            for (Node n : l) {
                if (j.cancelled) return null;
                String h = fullHash(n, buf, j);
                if (j.cancelled) return null;
                if (h != null) addTo(m, h, n);
                fullDone += sz;
                long now = SystemClock.uptimeMillis();
                if (now - last > 150) {
                    last = now;
                    int pct = fullTotal > 0 ? (int) (fullDone * 100 / fullTotal) : 100;
                    msg.post("Step 2 of 2 · Comparing contents: " + pct + "% (" + Ui.size(fullDone) + " of " + Ui.size(fullTotal) + ")");
                }
            }
            for (ArrayList<Node> g : m.values()) if (g.size() > 1) out.add(new Group(sz, g));
        }
        for (Group g : out) Collections.sort(g.files, (x, y) -> Long.compare(y.modified, x.modified)); // newest first
        Collections.sort(out, (x, y) -> Long.compare(y.wasted(), x.wasted()));
        return out;
    }

    private static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static String quickHash(Node n, byte[] buf) {
        try (RandomAccessFile f = new RandomAccessFile(n.path(), "r")) {
            MessageDigest md = MessageDigest.getInstance("MD5");
            long len = f.length();
            if (len != n.size) return null; // changed since the scan
            if (len <= 2L * QUICK) {
                f.readFully(buf, 0, (int) len);
                md.update(buf, 0, (int) len);
            } else {
                f.readFully(buf, 0, QUICK);
                md.update(buf, 0, QUICK);
                f.seek(len - QUICK);
                f.readFully(buf, 0, QUICK);
                md.update(buf, 0, QUICK);
            }
            return hex(md.digest());
        } catch (Exception e) {
            return null;
        }
    }

    private static String fullHash(Node n, byte[] buf, Job j) {
        try (FileInputStream in = new FileInputStream(n.path())) {
            MessageDigest md = MessageDigest.getInstance("MD5");
            int r;
            while ((r = in.read(buf)) > 0) {
                if (j.cancelled) return null;
                md.update(buf, 0, r);
            }
            return hex(md.digest());
        } catch (Exception e) {
            return null;
        }
    }

    private void rebuildRows() {
        rows.clear();
        if (groups == null) return;
        for (Iterator<Group> it = groups.iterator(); it.hasNext(); ) {
            Group g = it.next();
            g.files.removeIf(n -> n.deleted);
            if (g.files.size() < 2) it.remove();
        }
        for (Group g : groups) {
            rows.add(g);
            rows.addAll(g.files);
        }
    }

    /** Selects every copy except the newest (or oldest) one in each group. */
    private void autoSelect(boolean keepNewest) {
        if (groups == null) return;
        sel.clear();
        for (Group g : groups) {
            // files are sorted newest first
            int keep = keepNewest ? 0 : g.files.size() - 1;
            for (int i = 0; i < g.files.size(); i++) if (i != keep) sel.add(g.files.get(i));
        }
        refresh();
    }

    private void deleteSelected() {
        int every = 0;
        if (groups != null) {
            for (Group g : groups) {
                boolean all = true;
                for (Node n : g.files) {
                    if (!sel.contains(n)) {
                        all = false;
                        break;
                    }
                }
                if (all) every++;
            }
        }
        String warn = every > 0
                ? "⚠️ In " + every + (every == 1 ? " group" : " groups") + " you selected every copy, so no copy of that file will be left."
                : null;
        Actions.confirmDelete(a, sel, warn, () -> {
            sel.clear();
            refresh();
        });
    }

    @Override
    void onShown() {
        refresh();
    }

    @Override
    void onTreeChanged() {
        sel.removeIf(n -> n.deleted);
        if (groups != null && a.root != null && !groups.isEmpty()
                && Tree.top(groups.get(0).files.get(0)) != a.root) {
            groups = null; // results belong to an older scan
        }
        rebuildRows();
        if (pendingFind && a.root != null && !a.scanning) {
            pendingFind = false;
            find();
            return;
        }
        refresh();
    }

    @Override
    void onScanState() {
        if (!a.scanning && a.root == null) pendingFind = false;
        refresh();
    }

    @Override
    boolean onBack() {
        if (!sel.isEmpty()) {
            sel.clear();
            refresh();
            return true;
        }
        return false;
    }

    private void refresh() {
        if (view == null) return;
        minBtn.setText("Min size: " + MIN_LABELS[minIdx] + " ▾");
        boolean busy = job != null;
        findBtn.setText(busy ? "Cancel" : (groups == null ? "Find duplicates" : "Search again"));
        Ui.style(findBtn, !busy);
        Ui.enable(minBtn, !busy);

        String text;
        if (busy) {
            text = progress;
        } else if (pendingFind && a.scanning) {
            text = "Scanning storage first…\n" + a.scanStatus();
        } else if (groups == null) {
            text = "Find files that are exact copies of each other. Files are compared by their contents, not just their names.";
        } else if (groups.isEmpty()) {
            text = "No duplicate files found (checked files of " + MIN_LABELS[minIdx].toLowerCase() + (minIdx == 0 ? "" : " or more") + ").";
        } else {
            long wasted = 0;
            int copies = 0;
            for (Group g : groups) {
                wasted += g.wasted();
                copies += g.files.size() - 1;
            }
            text = Ui.count(groups.size()) + " sets of duplicates · " + Ui.count(copies) + " extra copies\nYou can free up to " + Ui.size(wasted)
                    + ".\nTap files to choose which to delete, or use Keep newest / Keep oldest.";
        }
        summary.setText(text);
        helpers.setVisibility(groups != null && !groups.isEmpty() && !busy ? View.VISIBLE : View.GONE);
        if (rows.isEmpty()) {
            emptyText.setText(busy ? "Looking for duplicates…" : "");
        }
        emptyText.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
        selBar.update(sel);
    }
}
