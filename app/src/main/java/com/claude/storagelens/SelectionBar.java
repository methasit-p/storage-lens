package com.claude.storagelens;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collection;

/** Bottom bar shown while items are selected: "3 selected · 1.2 GB   [Cancel] [Delete]". */
final class SelectionBar extends LinearLayout {
    private final TextView label;

    SelectionBar(Context c, final Runnable onCancel, final Runnable onDelete) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        setBackgroundColor(Ui.CARD2);
        setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(10), Ui.dp(10));
        label = Ui.text(c, "", 14, Ui.TEXT, true);
        addView(label, Ui.weight());
        TextView cancel = Ui.button(c, "Cancel", false);
        cancel.setOnClickListener(v -> onCancel.run());
        addView(cancel, Ui.withMargins(Ui.wrap(), 0, 0, 8, 0));
        TextView delete = Ui.button(c, "🗑 Delete", false);
        delete.setBackground(Ui.rounded(Ui.DANGER, 18));
        delete.setTextColor(0xFFFFFFFF);
        delete.setOnClickListener(v -> onDelete.run());
        addView(delete, Ui.wrap());
        setVisibility(GONE);
    }

    void update(Collection<Node> sel) {
        if (sel.isEmpty()) {
            setVisibility(View.GONE);
            return;
        }
        setVisibility(View.VISIBLE);
        label.setText(sel.size() + " selected · " + Ui.size(Actions.totalSize(sel)));
    }
}
