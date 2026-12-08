package com.claude.storagelens;

import android.os.SystemClock;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;

/** Walks a folder and builds the size tree. Runs on a background thread. */
final class Scanner {
    interface Progress {
        void update(int files, long bytes, String folder);
    }

    volatile boolean cancelled;
    private final Progress progress;
    private int files;
    private long bytes;
    private long lastReport;

    Scanner(Progress progress) {
        this.progress = progress;
    }

    Node scan(File dir) {
        Node root = new Node(dir.getAbsolutePath(), true, null);
        root.modified = dir.lastModified();
        scanInto(root, dir);
        if (progress != null) progress.update(files, bytes, "");
        return root;
    }

    /** Fills an empty folder node with everything under {@code dir}. */
    void scanInto(Node node, File dir) {
        File[] list = dir.listFiles();
        if (list == null) {
            node.error = true;
            node.children = new ArrayList<>(0);
            return;
        }
        ArrayList<Node> kids = new ArrayList<>(list.length);
        node.children = kids;
        if (progress != null) {
            long now = SystemClock.uptimeMillis();
            if (now - lastReport > 120) {
                lastReport = now;
                progress.update(files, bytes, dir.getPath());
            }
        }
        for (File f : list) {
            if (cancelled) break;
            if (f.isDirectory()) {
                if (Tree.isLink(f)) continue;
                Node c = new Node(f.getName(), true, node);
                c.modified = f.lastModified();
                scanInto(c, f);
                node.size += c.size;
                node.files += c.files;
                node.folders += c.folders + 1;
                kids.add(c);
            } else {
                Node c = new Node(f.getName(), false, node);
                c.size = f.length();
                c.modified = f.lastModified();
                c.files = 1;
                c.cat = Ui.category(c.name);
                node.size += c.size;
                node.files++;
                kids.add(c);
                files++;
                bytes += c.size;
            }
        }
        Collections.sort(kids, Tree.BY_SIZE);
    }
}
