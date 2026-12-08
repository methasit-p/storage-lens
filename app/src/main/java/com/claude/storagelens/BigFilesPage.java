package com.claude.storagelens;

import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.PriorityQueue;

/** The biggest files on the device, with a breakdown by type (videos, images, …). */
final class BigFilesPage extends Page {
    private static final int LIMIT = 300;

    private LinearLayout view;
    private LinearLayout chips;
    private TextView status, scanBtn, emptyText;
    private ListView list;
    private SelectionBar selBar;
    private BaseAdapter adapter;

    private final ArrayList<Node> items = new ArrayList<>();
    private final LinkedHashSet<Node> sel = new LinkedHashSet<>();
    private final long[] catBytes = new long[Ui.CAT_COUNT];
    private final int[] catCount = new int[Ui.CAT_COUNT];
    private int filter = -1; // -1 = all types

    BigFilesPage(MainActivity a) {
        super(a);
    }

    @Override
    View view() {
        if (view != null) return view;
        view = Ui.vbox(a);

        LinearLayout head = Ui.hbox(a);
        head.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(12), Ui.dp(4));
        status = Ui.text(a, "", 13, Ui.SUB, false);
        head.addView(status, Ui.weight());
        scanBtn = Ui.button(a, "Scan", true);
        scanBtn.setOnClickListener(v -> {
            if (a.scanning) a.cancelScan();
            else a.startScan();
        });
        head.addView(scanBtn, Ui.withMargins(Ui.wrap(), 8, 0, 0, 0));
        view.addView(head, Ui.fill());

        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        chips = Ui.hbox(a);
        chips.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(8));
        hs.addView(chips);
        view.addView(hs, Ui.fill());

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
                r.icon.setText(s ? "✅" : Ui.CAT_EMOJI[n.cat]);
                r.name.setText(n.name);
                r.sub.setText(Ui.where(a, n.parent));
                r.size.setText(Ui.size(n.size));
                r.right2.setText(Ui.date(n.modified));
                long max = items.isEmpty() ? 0 : items.get(0).size;
                r.bar.set(max > 0 ? (float) ((double) n.size / max) : 0f, Ui.CAT_COLOR[n.cat]);
                r.root.setBackgroundColor(s ? Ui.SELECTED : 0);
                return r.root;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            Node n = items.get(pos);
            if (!sel.isEmpty()) toggle(n);
            else Actions.fileMenu(a, n, true);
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

    @Override
    void onShown() {
        recompute();
        refresh();
    }

    @Override
    void onTreeChanged() {
        sel.removeIf(x -> x.deleted);
        if (view == null) return;
        recompute();
        refresh();
    }

    @Override
    void onScanState() {
        if (view != null) refreshStatus();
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

    private void recompute() {
        Arrays.fill(catBytes, 0);
        Arrays.fill(catCount, 0);
        items.clear();
        Node r = a.root;
        if (r == null) return;
        PriorityQueue<Node> heap = new PriorityQueue<>(LIMIT + 1, (x, y) -> Long.compare(x.size, y.size));
        ArrayDeque<Node> stack = new ArrayDeque<>();
        stack.push(r);
        while (!stack.isEmpty()) {
            Node n = stack.pop();
            if (n.dir) {
                if (n.children != null) for (Node c : n.children) stack.push(c);
                continue;
            }
            catBytes[n.cat] += n.size;
            catCount[n.cat]++;
            if (filter >= 0 && n.cat != filter) continue;
            if (heap.size() < LIMIT) heap.add(n);
            else if (n.size > heap.peek().size) {
                heap.poll();
                heap.add(n);
            }
        }
        items.addAll(heap);
        Collections.sort(items, Tree.BY_SIZE);
    }

    private void refreshStatus() {
        scanBtn.setText(a.scanning ? "Cancel" : (a.root == null ? "Scan" : "Rescan"));
        Ui.style(scanBtn, !a.scanning);
        if (a.scanning) status.setText(a.scanStatus());
        else if (a.root == null) status.setText("No scan yet");
        else status.setText("Top " + items.size() + " biggest " + (filter < 0 ? "files" : Ui.CAT_NAME[filter].toLowerCase()));
    }

    private void refresh() {
        if (view == null) return;
        refreshStatus();
        chips.removeAllViews();
        if (a.root != null) {
            long all = 0;
            for (long b : catBytes) all += b;
            addChip("All  " + Ui.size(all), -1);
            Integer[] order = new Integer[Ui.CAT_COUNT];
            for (int i = 0; i < order.length; i++) order[i] = i;
            Arrays.sort(order, (x, y) -> Long.compare(catBytes[y], catBytes[x]));
            for (int c : order) {
                if (catCount[c] == 0) continue;
                addChip(Ui.CAT_EMOJI[c] + " " + Ui.CAT_NAME[c] + "  " + Ui.size(catBytes[c]), c);
            }
        }
        if (a.root == null) {
            emptyText.setText(a.scanning ? "Scanning your storage…" : "Scan your storage to find the biggest files.");
        } else if (items.isEmpty()) {
            emptyText.setText("No files of this type.");
        }
        emptyText.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
        selBar.update(sel);
    }

    private void addChip(String label, final int cat) {
        TextView chip = Ui.button(a, label, cat == filter);
        chip.setTextSize(13);
        chip.setOnClickListener(v -> {
            filter = cat;
            sel.clear();
            recompute();
            refresh();
            list.setSelection(0);
        });
        chips.addView(chip, Ui.withMargins(Ui.wrap(), 4, 0, 4, 0));
    }
}
