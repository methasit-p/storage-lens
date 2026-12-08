package com.claude.storagelens;

import android.view.View;

/** One tab of the app. */
abstract class Page {
    final MainActivity a;

    Page(MainActivity a) {
        this.a = a;
    }

    abstract View view();

    /** Pages that read files need "All files access" first. */
    boolean needsStorage() {
        return true;
    }

    void onShown() {}

    /** Called after a scan finishes or after something was deleted. */
    void onTreeChanged() {}

    /** Called while a scan is running, to update progress text. */
    void onScanState() {}

    /** Return true if the page handled the Back button. */
    boolean onBack() {
        return false;
    }
}
