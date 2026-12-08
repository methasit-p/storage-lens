package com.claude.storagelens;

import java.io.File;
import java.util.ArrayList;

/** One file or folder in the scanned tree. Folder sizes are the sum of everything inside. */
final class Node {
    /** File name, or the full path for the root of a scan. */
    final String name;
    final boolean dir;
    Node parent;
    ArrayList<Node> children; // null for files

    long size;
    long modified;
    int files;    // files in this subtree (1 for a file)
    int folders;  // folders inside this subtree (not counting itself)
    byte cat = Ui.CAT_OTHER;
    boolean error;   // folder could not be read
    boolean deleted; // removed from disk / from the tree

    Node(String name, boolean dir, Node parent) {
        this.name = name;
        this.dir = dir;
        this.parent = parent;
    }

    String path() {
        if (parent == null) return name;
        StringBuilder sb = new StringBuilder(128);
        build(sb);
        return sb.toString();
    }

    private void build(StringBuilder sb) {
        if (parent == null) {
            sb.append(name);
            return;
        }
        parent.build(sb);
        sb.append('/').append(name);
    }

    File file() {
        return new File(path());
    }
}
