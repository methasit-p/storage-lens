package com.claude.storagelens;

import android.app.AlertDialog;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** Open, share and delete — shared by every tab. */
final class Actions {
    private Actions() {}

    /** Drops items whose parent folder is also selected (so nothing is counted or deleted twice). */
    static ArrayList<Node> topLevel(Collection<Node> in) {
        HashSet<Node> set = new HashSet<>(in);
        ArrayList<Node> out = new ArrayList<>();
        for (Node n : in) {
            if (n.deleted) continue;
            boolean covered = false;
            for (Node p = n.parent; p != null; p = p.parent) {
                if (set.contains(p)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) out.add(n);
        }
        return out;
    }

    static long totalSize(Collection<Node> in) {
        long t = 0;
        for (Node n : topLevel(in)) t += n.size;
        return t;
    }

    static void fileMenu(final MainActivity a, final Node n, boolean showFolder) {
        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<Runnable> acts = new ArrayList<>();
        labels.add("Open");
        acts.add(() -> open(a, n));
        labels.add("Share");
        acts.add(() -> share(a, n));
        if (showFolder) {
            labels.add("Show in folder");
            acts.add(() -> a.showInFolder(n));
        }
        labels.add("Delete");
        acts.add(() -> confirmDelete(a, Collections.singletonList(n), null, null));
        new AlertDialog.Builder(a)
                .setTitle(n.name + "  ·  " + Ui.size(n.size))
                .setItems(labels.toArray(new String[0]), (d, which) -> acts.get(which).run())
                .show();
    }

    static void open(MainActivity a, Node n) {
        File f = n.file();
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(FilesProvider.uriFor(f), FilesProvider.mime(f.getName()))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(Intent.createChooser(i, "Open with"));
        } catch (Exception e) {
            Toast.makeText(a, "No app can open this file", Toast.LENGTH_SHORT).show();
        }
    }

    static void share(MainActivity a, Node n) {
        File f = n.file();
        Uri u = FilesProvider.uriFor(f);
        Intent i = new Intent(Intent.ACTION_SEND)
                .setType(FilesProvider.mime(f.getName()))
                .putExtra(Intent.EXTRA_STREAM, u)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(Intent.createChooser(i, "Share"));
        } catch (Exception e) {
            Toast.makeText(a, "No app can share this file", Toast.LENGTH_SHORT).show();
        }
    }

    /** Asks first, then deletes permanently. {@code warning} is an optional extra line. */
    static void confirmDelete(final MainActivity a, Collection<Node> input, String warning, final Runnable after) {
        final ArrayList<Node> nodes = topLevel(input);
        if (nodes.isEmpty()) return;
        long total = 0;
        long files = 0;
        for (Node n : nodes) {
            total += n.size;
            files += n.files;
        }
        StringBuilder msg = new StringBuilder();
        if (warning != null) msg.append(warning).append("\n\n");
        msg.append("These will be permanently deleted from your phone:\n\n");
        int shown = Math.min(6, nodes.size());
        for (int i = 0; i < shown; i++) {
            Node n = nodes.get(i);
            msg.append(n.dir ? "📁 " : "• ").append(n.name).append("  (").append(Ui.size(n.size)).append(")\n");
        }
        if (nodes.size() > shown) msg.append("…and ").append(nodes.size() - shown).append(" more\n");
        msg.append("\nTotal: ").append(Ui.size(total)).append(" in ").append(Ui.count(files))
                .append(files == 1 ? " file" : " files").append(".\nThis can't be undone.");
        new AlertDialog.Builder(a)
                .setTitle("Delete " + nodes.size() + (nodes.size() == 1 ? " item?" : " items?"))
                .setMessage(msg.toString())
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> doDelete(a, nodes, after))
                .show();
    }

    private static void doDelete(final MainActivity a, final ArrayList<Node> nodes, final Runnable after) {
        final AlertDialog progress = new AlertDialog.Builder(a)
                .setMessage("Deleting…")
                .setCancelable(false)
                .show();
        // Paths and sizes are read here, on the main thread, before anything changes.
        final ArrayList<String> paths = new ArrayList<>();
        final ArrayList<String> mediaPaths = new ArrayList<>();
        for (Node n : nodes) {
            paths.add(n.path());
            collectFilePaths(n, mediaPaths, 3000);
        }
        new Thread(() -> {
            final boolean[] gone = new boolean[nodes.size()];
            final Node[] fresh = new Node[nodes.size()];
            for (int i = 0; i < nodes.size(); i++) {
                Node n = nodes.get(i);
                File f = new File(paths.get(i));
                Tree.deleteRecursive(f);
                gone[i] = !f.exists();
                if (!gone[i] && n.dir) {
                    // Some files inside could not be deleted: re-measure what is left.
                    Node copy = new Node(n.name, true, null);
                    copy.modified = f.lastModified();
                    new Scanner(null).scanInto(copy, f);
                    fresh[i] = copy;
                }
            }
            a.main.post(() -> {
                long freed = 0;
                int failed = 0;
                for (int i = 0; i < nodes.size(); i++) {
                    Node n = nodes.get(i);
                    if (n.deleted) continue;
                    if (gone[i]) {
                        freed += n.size;
                        Tree.detach(n);
                    } else {
                        failed++;
                        if (fresh[i] != null) {
                            freed += n.size - fresh[i].size;
                            Tree.replace(n, fresh[i]);
                        }
                    }
                }
                try {
                    progress.dismiss();
                } catch (Exception ignored) {
                }
                if (!mediaPaths.isEmpty()) {
                    // Tell the gallery / music apps the files are gone.
                    MediaScannerConnection.scanFile(a, mediaPaths.toArray(new String[0]), null, null);
                }
                String text = "Freed " + Ui.size(Math.max(0, freed));
                if (failed > 0) text += " · " + failed + (failed == 1 ? " item" : " items") + " couldn't be fully deleted";
                Toast.makeText(a, text, Toast.LENGTH_LONG).show();
                a.onTreeChanged();
                if (after != null) after.run();
            });
        }, "delete").start();
    }

    private static void collectFilePaths(Node n, List<String> out, int cap) {
        ArrayDeque<Node> stack = new ArrayDeque<>();
        stack.push(n);
        while (!stack.isEmpty() && out.size() < cap) {
            Node x = stack.pop();
            if (x.dir) {
                if (x.children != null) for (Node c : x.children) stack.push(c);
            } else {
                out.add(x.path());
            }
        }
    }
}
