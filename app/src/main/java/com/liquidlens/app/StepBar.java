package com.liquidlens.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Four-segment workflow indicator: TARGET / DISCOVER / SCAN / RESULTS. */
final class StepBar extends View {
    private static final String[] NAMES = {"Target", "Discover", "Scan", "Results"};
    private final Paint seg = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float[] fill = new float[4];
    private int step;

    StepBar(Context c) {
        super(c);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextSize(Ui.dp(c, 9.5f));
        label.setLetterSpacing(0.2f);
        fill[0] = 1;
    }

    void setStep(int s) {
        step = s;
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            ValueAnimator a = ValueAnimator.ofFloat(fill[i], i <= s ? 1f : 0f);
            a.setDuration(500);
            a.addUpdateListener(x -> { fill[idx] = (float) x.getAnimatedValue(); invalidate(); });
            a.start();
        }
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(getContext(), 34)); }

    @Override protected void onDraw(Canvas c) {
        float gap = Ui.dp(getContext(), 6), w = (getWidth() - gap * 3) / 4f, th = Ui.dp(getContext(), 4);
        for (int i = 0; i < 4; i++) {
            float x = i * (w + gap);
            r.set(x, 0, x + w, th);
            seg.setColor(Ui.alpha(0xFFFFFFFF, 0.12f));
            c.drawRoundRect(r, th, th, seg);
            if (fill[i] > 0.01f) {
                r.set(x, 0, x + w * fill[i], th);
                seg.setColor(i == step ? Ui.CYAN : Ui.mix(Ui.CYAN, Ui.VIOLET, 0.6f));
                if (i == step) seg.setShadowLayer(Ui.dp(getContext(), 6), 0, 0, Ui.CYAN); else seg.clearShadowLayer();
                c.drawRoundRect(r, th, th, seg);
                seg.clearShadowLayer();
            }
            label.setColor(i == step ? Ui.TEXT : Ui.TEXT3);
            c.drawText(NAMES[i].toUpperCase(), x, th + Ui.dp(getContext(), 17), label);
        }
    }
}
