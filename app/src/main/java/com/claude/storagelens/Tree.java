package com.claude.storagelens;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Helpers that keep folder totals correct when things are deleted. All tree changes run on the main thread. */
final class Tree {
    private Tree() {}

    static final Comparator<Node> BY_SIZE = (x, y) -> Long.compare(y.size, x.size);

    static Node top(Node n) {
        while (n.parent != null) n = n.parent;
        return n;
    }

    static void markDeleted(Node n) {
        ArrayDeque<Node> stack = new ArrayDeque<>();
        stack.push(n);
        while (!stack.isEmpty()) {
            Node x = stack.pop();
            x.deleted = true;
            if (x.children != null) for (Node c : x.children) stack.push(c);
        }
    }

    /** The node is gone from disk: unhook it and subtract it from every parent folder. */
    static void detach(Node n) {
        Node p = n.parent;
        if (p != null && p.children != null) p.children.remove(n);
        long s = n.size;
        int f = n.files;
        int d = n.dir ? n.folders + 1 : 0;
        for (Node x = p; x != null; x = x.parent) {
            x.size -= s;
            x.files -= f;
            x.folders -= d;
        }
        markDeleted(n);
        resortUp(p);
    }

    /** A folder was only partly deleted: swap in a freshly scanned copy and fix the totals. */
    static void replace(Node old, Node fresh) {
        Node p = old.parent;
        fresh.parent = p;
        if (p != null && p.children != null) {
            int i = p.children.indexOf(old);
            if (i >= 0) p.children.set(i, fresh);
        }
        long ds = fresh.size - old.size;
        int df = fresh.files - old.files;
        int dd = fresh.folders - old.folders;
        for (Node x = p; x != null; x = x.parent) {
            x.size += ds;
            x.files += df;
            x.folders += dd;
        }
        markDeleted(old);
        resortUp(p);
    }

    static void resortUp(Node p) {
        for (Node x = p; x != null; x = x.parent) {
            if (x.children != null) Collections.sort(x.children, BY_SIZE);
        }
    }

    static void collectFiles(Node root, long minSize, List<Node> out) {
        ArrayDeque<Node> stack = new ArrayDeque<>();
        stack.push(root);
        while (!stack.isEmpty()) {
            Node n = stack.pop();
            if (n.deleted) continue;
            if (n.dir) {
                if (n.children != null) for (Node c : n.children) stack.push(c);
            } else if (n.size >= minSize) {
                out.add(n);
            }
        }
    }

    static boolean isLink(File f) {
        try {
            return Files.isSymbolicLink(f.toPath());
        } catch (Throwable t) {
            return false;
        }
    }

    /** Deletes a file, or a folder with everything in it. Never follows folder links. */
    static void deleteRecursive(File f) {
        if (f.isDirectory() && !isLink(f)) {
            File[] list = f.listFiles();
            if (list != null) for (File c : list) deleteRecursive(c);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
