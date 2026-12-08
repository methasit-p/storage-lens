package com.claude.storagelens;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A thin rounded bar showing what share of the parent something takes. */
final class BarView extends View {
    private float frac;
    private int color = Ui.ACCENT;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    BarView(Context c) {
        super(c);
    }

    void set(float frac, int color) {
        this.frac = Math.max(0f, Math.min(1f, frac));
        this.color = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), r = h / 2f;
        paint.setColor(Ui.TRACK);
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, r, r, paint);
        if (frac > 0f) {
            paint.setColor(color);
            rect.set(0, 0, Math.max(h, w * frac), h);
            canvas.drawRoundRect(rect, r, r, paint);
        }
    }
}
