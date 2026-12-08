package com.claude.storagelens;

import android.app.AlertDialog;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Installed apps sorted by how much space they use, with Uninstall / App info shortcuts. */
final class AppsPage extends Page {
    static final class App {
        String pkg, label;
        Drawable icon;
        boolean system, exact;
        long app, data, cache;

        long total() {
            return app + data;
        }
    }

    private LinearLayout view;
    private LinearLayout banner;
    private TextView header, sysBtn, emptyText;
    private ListView list;
    private BaseAdapter adapter;

    private final ArrayList<App> all = new ArrayList<>();
    private final ArrayList<App> shown = new ArrayList<>();
    private boolean loading, loaded, loadedWithUsage, showSystem;
    private String progress = "";
    private String pendingPkg; // app we sent to Uninstall / App info; re-check it on return

    AppsPage(MainActivity a) {
        super(a);
    }

    @Override
    boolean needsStorage() {
        return false;
    }

    @Override
    View view() {
        if (view != null) return view;
        view = Ui.vbox(a);

        // Banner asking for Usage access (needed to see data + cache sizes)
        banner = Ui.card(a);
        TextView bt = Ui.text(a, "Right now only each app's install size is shown. Allow “Usage access” to see the full size of every app, including its data and cache.", 13, Ui.TEXT, false);
        banner.addView(bt, Ui.fill());
        TextView grant = Ui.button(a, "Allow usage access", true);
        grant.setOnClickListener(v -> openUsageSettings());
        LinearLayout.LayoutParams glp = Ui.withMargins(Ui.wrap(), 0, 10, 0, 0);
        banner.addView(grant, glp);
        view.addView(banner, Ui.cardLp());

        LinearLayout head = Ui.hbox(a);
        head.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(12), Ui.dp(6));
        header = Ui.text(a, "", 14, Ui.SUB, false);
        head.addView(header, Ui.weight());
        sysBtn = Ui.button(a, "", false);
        sysBtn.setTextSize(13);
        sysBtn.setOnClickListener(v -> {
            showSystem = !showSystem;
            refresh();
        });
        head.addView(sysBtn, Ui.wrap());
        view.addView(head, Ui.fill());

        FrameLayout wrap = new FrameLayout(a);
        list = Ui.list(a);
        emptyText = Ui.emptyText(a);
        wrap.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wrap.addView(emptyText, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        view.addView(wrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int i) {
                return shown.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                Ui.Row r = cv == null ? Ui.row(a, true) : (Ui.Row) cv.getTag();
                App x = shown.get(pos);
                r.img.setImageDrawable(x.icon);
                r.name.setText(x.label);
                if (x.exact) {
                    long dataOnly = Math.max(0, x.data - x.cache);
                    r.sub.setText("App " + Ui.size(x.app) + " · Data " + Ui.size(dataOnly) + " · Cache " + Ui.size(x.cache));
                } else {
                    r.sub.setText(x.pkg);
                }
                r.size.setText(Ui.size(x.total()));
                r.right2.setText(x.system ? "System" : "");
                long max = shown.isEmpty() ? 0 : shown.get(0).total();
                r.bar.set(max > 0 ? (float) ((double) x.total() / max) : 0f, x.system ? Ui.SUB : 0xFF5AA9FF);
                return r.root;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> appMenu(shown.get(pos)));
        return view;
    }

    @Override
    void onShown() {
        boolean usage = a.hasUsageAccess();
        if (!loaded && !loading) load();
        else if (loaded && usage && !loadedWithUsage) load(); // permission was just granted
        else if (pendingPkg != null) recheck(pendingPkg);
        pendingPkg = null;
        refresh();
    }

    private void openUsageSettings() {
        Toast.makeText(a, "Find “Storage Lens” in the list and turn it on", Toast.LENGTH_LONG).show();
        try {
            a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(a, "Open Settings > Apps > Special access > Usage access", Toast.LENGTH_LONG).show();
            }
        }
    }

    private static App build(ApplicationInfo ai, PackageManager pm, StorageStatsManager ssm, UserHandle user, boolean usage) {
        App x = new App();
        x.pkg = ai.packageName;
        CharSequence label = ai.loadLabel(pm);
        x.label = label == null ? ai.packageName : label.toString();
        try {
            x.icon = ai.loadIcon(pm);
        } catch (Exception ignored) {
        }
        x.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        if (usage && ssm != null) {
            try {
                UUID uuid = ai.storageUuid != null ? ai.storageUuid : StorageManager.UUID_DEFAULT;
                StorageStats st = ssm.queryStatsForPackage(uuid, ai.packageName, user);
                x.app = st.getAppBytes();
                x.data = st.getDataBytes();
                x.cache = st.getCacheBytes();
                x.exact = true;
            } catch (Exception ignored) {
            }
        }
        if (!x.exact) {
            long s = 0;
            try {
                if (ai.sourceDir != null) s += new File(ai.sourceDir).length();
                if (ai.splitSourceDirs != null) for (String sp : ai.splitSourceDirs) s += new File(sp).length();
            } catch (Exception ignored) {
            }
            x.app = s;
        }
        return x;
    }

    private void load() {
        if (loading) return;
        loading = true;
        progress = "Loading apps…";
        final boolean usage = a.hasUsageAccess();
        new Thread(() -> {
            PackageManager pm = a.getPackageManager();
            List<ApplicationInfo> infos = pm.getInstalledApplications(0);
            StorageStatsManager ssm = (StorageStatsManager) a.getSystemService(Context.STORAGE_STATS_SERVICE);
            UserHandle user = android.os.Process.myUserHandle();
            final ArrayList<App> res = new ArrayList<>();
            long last = 0;
            int i = 0;
            for (ApplicationInfo ai : infos) {
                res.add(build(ai, pm, ssm, user, usage));
                i++;
                long now = SystemClock.uptimeMillis();
                if (now - last > 150) {
                    last = now;
                    final String msg = "Loading apps… " + i + " / " + infos.size();
                    a.main.post(() -> {
                        progress = msg;
                        if (view != null) header.setText(msg);
                    });
                }
            }
            Collections.sort(res, (p, q) -> Long.compare(q.total(), p.total()));
            a.main.post(() -> {
                all.clear();
                all.addAll(res);
                loading = false;
                loaded = true;
                loadedWithUsage = usage;
                progress = "";
                refresh();
            });
        }, "apps").start();
    }

    /** After Uninstall / App info: drop the app if it's gone, or re-measure it. */
    private void recheck(final String pkg) {
        final boolean usage = a.hasUsageAccess();
        new Thread(() -> {
            PackageManager pm = a.getPackageManager();
            App fresh = null;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                fresh = build(ai, pm, (StorageStatsManager) a.getSystemService(Context.STORAGE_STATS_SERVICE),
                        android.os.Process.myUserHandle(), usage);
            } catch (PackageManager.NameNotFoundException gone) {
                // uninstalled
            }
            final App f = fresh;
            a.main.post(() -> {
                for (int i = 0; i < all.size(); i++) {
                    if (all.get(i).pkg.equals(pkg)) {
                        if (f == null) all.remove(i);
                        else all.set(i, f);
                        break;
                    }
                }
                Collections.sort(all, (p, q) -> Long.compare(q.total(), p.total()));
                refresh();
            });
        }, "app-recheck").start();
    }

    private void appMenu(final App x) {
        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<Runnable> acts = new ArrayList<>();
        if (!x.system) {
            labels.add("🗑 Uninstall");
            acts.add(() -> {
                pendingPkg = x.pkg;
                try {
                    a.startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + x.pkg)));
                } catch (Exception e) {
                    Toast.makeText(a, "Couldn't open the uninstall screen", Toast.LENGTH_SHORT).show();
                }
            });
        }
        labels.add("ℹ️ App info · clear cache or data");
        acts.add(() -> {
            pendingPkg = x.pkg;
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + x.pkg)));
        });
        final Intent launch = a.getPackageManager().getLaunchIntentForPackage(x.pkg);
        if (launch != null) {
            labels.add("▶️ Open app");
            acts.add(() -> a.startActivity(launch));
        }
        new AlertDialog.Builder(a)
                .setTitle(x.label + "  ·  " + Ui.size(x.total()))
                .setItems(labels.toArray(new String[0]), (d, which) -> acts.get(which).run())
                .show();
    }

    private void refresh() {
        if (view == null) return;
        boolean usage = a.hasUsageAccess();
        banner.setVisibility(usage ? View.GONE : View.VISIBLE);
        shown.clear();
        long total = 0;
        for (App x : all) {
            if (x.system && !showSystem) continue;
            shown.add(x);
            total += x.total();
        }
        sysBtn.setText(showSystem ? "System apps: shown" : "System apps: hidden");
        if (loading) header.setText(progress);
        else header.setText(shown.size() + " apps · " + Ui.size(total) + (usage ? "" : " (install size only)"));
        emptyText.setText(loading ? "Loading apps…" : "No apps to show.");
        emptyText.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }
}
