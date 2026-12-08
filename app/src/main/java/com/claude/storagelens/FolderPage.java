package com.claude.storagelens;

import android.os.StatFs;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;

/** TreeSize-style view: folders sorted by size, tap to go inside, long-press to select and delete. */
final class FolderPage extends Page {
    private LinearLayout view;
    private Node cur;
    private final ArrayList<Node> items = new ArrayList<>();
    private final LinkedHashSet<Node> sel = new LinkedHashSet<>();

    private TextView volumeText, usageText, statusText, pathText, emptyText, scanBtn, upBtn, hint;
    private BarView usageBar;
    private ListView list;
    private SelectionBar selBar;
    private BaseAdapter adapter;

    FolderPage(MainActivity a) {
        super(a);
    }

    @Override
    View view() {
        if (view != null) return view;
        view = Ui.vbox(a);

        // Storage summary card
        LinearLayout card = Ui.card(a);
        LinearLayout head = Ui.hbox(a);
        volumeText = Ui.text(a, "", 17, Ui.TEXT, true);
        volumeText.setOnClickListener(v -> a.chooseVolume());
        head.addView(volumeText, Ui.weight());
        scanBtn = Ui.button(a, "Scan", true);
        scanBtn.setOnClickListener(v -> {
            if (a.scanning) a.cancelScan();
            else a.startScan();
        });
        head.addView(scanBtn, Ui.wrap());
        card.addView(head, Ui.fill());
        usageText = Ui.text(a, "", 13, Ui.SUB, false);
        card.addView(usageText, Ui.withMargins(Ui.fill(), 0, 6, 0, 0));
        usageBar = new BarView(a);
        card.addView(usageBar, Ui.withMargins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(8)), 0, 8, 0, 0));
        statusText = Ui.text(a, "", 12, Ui.ACCENT, false);
        card.addView(statusText, Ui.withMargins(Ui.fill(), 0, 8, 0, 0));
        view.addView(card, Ui.cardLp());

        // Current path + Up button
        LinearLayout pathRow = Ui.hbox(a);
        pathRow.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(14), Ui.dp(6));
        upBtn = Ui.button(a, "⬆ Up", false);
        upBtn.setOnClickListener(v -> {
            if (cur != null && cur.parent != null) navigate(cur.parent, null);
        });
        pathRow.addView(upBtn, Ui.wrap());
        pathText = Ui.text(a, "", 13, Ui.SUB, false);
        pathText.setSingleLine(true);
        pathText.setEllipsize(TextUtils.TruncateAt.START);
        pathRow.addView(pathText, Ui.withMargins(Ui.weight(), 10, 0, 0, 0));
        view.addView(pathRow, Ui.fill());

        hint = Ui.text(a, "Tap a folder to open it · long-press to select for deleting", 11, Ui.SUB, false);
        hint.setPadding(Ui.dp(16), 0, Ui.dp(16), Ui.dp(4));
        view.addView(hint, Ui.fill());

        // List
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
                () -> Actions.confirmDelete(a, sel, null, () -> {
                    sel.clear();
                    refresh();
                }));
        view.addView(selBar, Ui.fill());

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return items.size();
            }

            @Override
            public Object getItem(int i) {
                return items.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                Ui.Row r = cv == null ? Ui.row(a, false) : (Ui.Row) cv.getTag();
                Node n = items.get(pos);
                boolean s = sel.contains(n);
                r.icon.setText(s ? "✅" : (n.dir ? "📁" : Ui.CAT_EMOJI[n.cat]));
                r.name.setText(n.name);
                if (n.dir) {
                    r.sub.setText(n.error ? "No access (protected by Android)"
                            : Ui.count(n.files) + (n.files == 1 ? " file" : " files")
                            + (n.folders > 0 ? " · " + Ui.count(n.folders) + (n.folders == 1 ? " folder" : " folders") : ""));
                } else {
                    r.sub.setText(Ui.CAT_NAME[n.cat] + " · " + Ui.date(n.modified));
                }
                long parentSize = cur != null ? cur.size : 0;
                float frac = parentSize > 0 ? (float) ((double) n.size / parentSize) : 0f;
                r.size.setText(Ui.size(n.size));
                r.right2.setText(Ui.pct(frac));
                r.bar.set(frac, n.dir ? Ui.ACCENT : Ui.CAT_COLOR[n.cat]);
                r.root.setBackgroundColor(s ? Ui.SELECTED : 0);
                return r.root;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            Node n = items.get(pos);
            if (!sel.isEmpty()) toggle(n);
            else if (n.dir) navigate(n, null);
            else Actions.fileMenu(a, n, false);
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            toggle(items.get(pos));
            return true;
        });
        return view;
    }

    private void toggle(Node n) {
        if (!sel.remove(n)) sel.add(n);
        adapter.notifyDataSetChanged();
        selBar.update(sel);
    }

    private void navigate(Node n, Node scrollTo) {
        cur = n;
        sel.clear();
        refresh();
        if (list == null) return;
        int idx = scrollTo == null ? 0 : Math.max(0, items.indexOf(scrollTo));
        list.setSelection(idx);
    }

    /** Opens the folder that contains {@code n} and scrolls to it. */
    void reveal(Node n) {
        if (n.parent != null && !n.parent.deleted) navigate(n.parent, n);
    }

    @Override
    void onShown() {
        if (cur == null && a.root != null) cur = a.root;
        refresh();
    }

    @Override
    void onTreeChanged() {
        Node r = a.root;
        if (r == null) cur = null;
        else if (cur == null || Tree.top(cur) != r) cur = r;
        else while (cur.deleted && cur.parent != null) cur = cur.parent;
        sel.removeIf(x -> x.deleted);
        refresh();
    }

    @Override
    void onScanState() {
        updateStatus();
    }

    @Override
    boolean onBack() {
        if (!sel.isEmpty()) {
            sel.clear();
            refresh();
            return true;
        }
        if (cur != null && cur.parent != null) {
            navigate(cur.parent, cur);
            return true;
        }
        return false;
    }

    private void updateStatus() {
        if (view == null) return;
        String[] vol = a.volumes.get(Math.min(a.volume, a.volumes.size() - 1));
        volumeText.setText(vol[0] + (a.volumes.size() > 1 ? "  ▾" : ""));
        try {
            StatFs fs = new StatFs(vol[1]);
            long total = fs.getTotalBytes();
            long free = fs.getAvailableBytes();
            long used = total - free;
            usageText.setText("Used " + Ui.size(used) + " of " + Ui.size(total) + "  ·  " + Ui.size(free) + " free");
            usageBar.set(total > 0 ? (float) ((double) used / total) : 0f, Ui.ACCENT);
        } catch (Exception e) {
            usageText.setText("");
        }
        scanBtn.setText(a.scanning ? "Cancel" : (a.root == null ? "Scan" : "Rescan"));
        Ui.style(scanBtn, !a.scanning);
        String status;
        if (a.scanning) status = a.scanStatus();
        else if (a.root != null)
            status = "Found " + Ui.size(a.root.size) + " in " + Ui.count(a.root.files) + " files. The rest is apps and the Android system — see the Apps tab.";
        else status = "";
        statusText.setText(status);
        statusText.setVisibility(status.isEmpty() ? View.GONE : View.VISIBLE);
        if (cur == null) {
            emptyText.setText(a.scanning ? "Scanning your storage…\nThis can take a minute on a full phone."
                    : "Tap Scan to see which folders and files take up your storage.");
        }
    }

    private void refresh() {
        if (view == null) return;
        items.clear();
        if (cur != null && cur.children != null) items.addAll(cur.children);
        updateStatus();
        String[] vol = a.volumes.get(Math.min(a.volume, a.volumes.size() - 1));
        pathText.setText(cur == null ? vol[0] : Ui.where(a, cur) + "  ·  " + Ui.size(cur.size));
        Ui.enable(upBtn, cur != null && cur.parent != null);
        hint.setVisibility(cur == null ? View.GONE : View.VISIBLE);
        if (cur != null && items.isEmpty()) {
            emptyText.setText(cur.error ? "Android doesn't let apps look inside this folder." : "This folder is empty.");
        }
        emptyText.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
        selBar.update(sel);
    }
}
