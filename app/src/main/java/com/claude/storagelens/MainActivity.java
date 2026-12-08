package com.claude.storagelens;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    final Handler main = new Handler(Looper.getMainLooper());

    /** {label, absolute path} for internal storage and any SD card / USB drive. */
    final List<String[]> volumes = new ArrayList<>();
    int volume;

    /** Result of the last finished scan, or null. */
    Node root;
    boolean scanning;
    private int scanFiles;
    private long scanBytes;
    private String scanFolder = "";
    private Scanner scanner;
    private boolean autoScanned;

    private FrameLayout content;
    private final TextView[] tabs = new TextView[4];
    private Page[] pages;
    private int current;
    private View permissionView;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.density = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.CARD);
        loadVolumes();

        LinearLayout rootView = Ui.vbox(this);
        rootView.setBackgroundColor(Ui.BG);

        TextView title = Ui.text(this, "Storage Lens", 22, Ui.TEXT, true);
        title.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(2));
        rootView.addView(title, Ui.fill());

        content = new FrameLayout(this);
        rootView.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout nav = Ui.hbox(this);
        nav.setBackgroundColor(Ui.CARD);
        String[] labels = {"🗂️\nFolders", "📈\nLargest", "📱\nApps", "📑\nDuplicates"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, labels[i], 12, Ui.SUB, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            t.setOnClickListener(v -> showTab(idx));
            nav.addView(t, Ui.weight());
            tabs[i] = t;
        }
        rootView.addView(nav, Ui.fill());

        pages = new Page[]{new FolderPage(this), new BigFilesPage(this), new AppsPage(this), new DupPage(this)};
        setContentView(rootView);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasStorageAccess() && root == null && !scanning && !autoScanned) {
            autoScanned = true;
            startScan();
        }
        showTab(current);
    }

    void showTab(int i) {
        current = i;
        for (int t = 0; t < tabs.length; t++) tabs[t].setTextColor(t == i ? Ui.ACCENT : Ui.SUB);
        content.removeAllViews();
        Page p = pages[i];
        if (p.needsStorage() && !hasStorageAccess()) {
            content.addView(permissionView());
            return;
        }
        View v = p.view();
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        content.addView(v);
        p.onShown();
    }

    @Override
    public void onBackPressed() {
        if (pages != null && pages[current].onBack()) return;
        if (current != 0) {
            showTab(0);
            return;
        }
        super.onBackPressed();
    }

    // ---------------- permissions ----------------

    boolean hasStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (hasStorageAccess() && root == null && !scanning) {
            autoScanned = true;
            startScan();
        }
        showTab(current);
    }

    boolean hasUsageAccess() {
        try {
            AppOpsManager ops = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName());
            if (mode == AppOpsManager.MODE_DEFAULT) {
                return checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED;
            }
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private View permissionView() {
        if (permissionView != null) return permissionView;
        LinearLayout box = Ui.vbox(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(28), Ui.dp(28), Ui.dp(28), Ui.dp(28));
        TextView icon = Ui.text(this, "🔐", 48, Ui.TEXT, false);
        icon.setGravity(Gravity.CENTER);
        box.addView(icon, Ui.wrap());
        TextView h = Ui.text(this, "Allow access to your files", 20, Ui.TEXT, true);
        h.setGravity(Gravity.CENTER);
        box.addView(h, Ui.withMargins(Ui.wrap(), 0, 12, 0, 8));
        TextView body = Ui.text(this,
                "Storage Lens needs “All files access” to measure your folders, find big and duplicate files, "
                        + "and delete the ones you choose.\n\nEverything stays on your phone. Nothing is uploaded.",
                14, Ui.SUB, false);
        body.setGravity(Gravity.CENTER);
        box.addView(body, Ui.wrap());
        TextView b = Ui.button(this, "Grant access", true);
        b.setOnClickListener(v -> requestStorageAccess());
        box.addView(b, Ui.withMargins(Ui.wrap(), 0, 20, 0, 0));
        permissionView = box;
        return box;
    }

    // ---------------- volumes & scanning ----------------

    private void loadVolumes() {
        volumes.clear();
        File[] dirs = getExternalFilesDirs(null);
        int n = 0;
        if (dirs != null) {
            for (File d : dirs) {
                if (d == null) continue;
                String p = d.getAbsolutePath();
                int i = p.indexOf("/Android/data/");
                if (i <= 0) continue;
                String label = n == 0 ? "Internal storage" : (n == 1 ? "SD card" : "External drive " + n);
                volumes.add(new String[]{label, p.substring(0, i)});
                n++;
            }
        }
        if (volumes.isEmpty()) {
            volumes.add(new String[]{"Internal storage", Environment.getExternalStorageDirectory().getAbsolutePath()});
        }
    }

    void chooseVolume() {
        loadVolumes();
        if (volumes.size() <= 1) return;
        String[] labels = new String[volumes.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = volumes.get(i)[0];
        new AlertDialog.Builder(this)
                .setTitle("Choose storage")
                .setItems(labels, (d, which) -> {
                    if (which == volume && root != null) return;
                    cancelScan();
                    volume = which;
                    root = null;
                    onTreeChanged();
                    startScan();
                })
                .show();
    }

    void startScan() {
        if (scanning) return;
        if (volume >= volumes.size()) volume = 0;
        scanning = true;
        scanFiles = 0;
        scanBytes = 0;
        scanFolder = "";
        final String base = volumes.get(volume)[1];
        final Scanner[] holder = new Scanner[1];
        final Scanner s = new Scanner((files, bytes, folder) -> main.post(() -> {
            if (scanner != holder[0]) return;
            scanFiles = files;
            scanBytes = bytes;
            scanFolder = folder.startsWith(base) ? folder.substring(base.length()) : folder;
            onScanState();
        }));
        holder[0] = s;
        scanner = s;
        onScanState();
        new Thread(null, () -> {
            final Node result = s.scan(new File(base));
            main.post(() -> {
                if (scanner != s) return; // cancelled or replaced
                scanner = null;
                scanning = false;
                if (!s.cancelled) {
                    root = result;
                    onTreeChanged();
                }
                onScanState();
            });
        }, "scan", 32L * 1024 * 1024).start();
    }

    void cancelScan() {
        Scanner s = scanner;
        if (s == null) return;
        s.cancelled = true;
        scanner = null;
        scanning = false;
        onScanState();
    }

    String scanStatus() {
        return "Scanning… " + Ui.count(scanFiles) + " files · " + Ui.size(scanBytes)
                + (scanFolder.isEmpty() ? "" : "\n" + scanFolder);
    }

    void onScanState() {
        for (Page p : pages) p.onScanState();
    }

    void onTreeChanged() {
        for (Page p : pages) p.onTreeChanged();
    }

    void showInFolder(Node n) {
        showTab(0);
        ((FolderPage) pages[0]).reveal(n);
    }
}
