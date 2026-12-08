package com.liquidlens.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/** Radar-style progress ring: gradient arc with a glowing head, rotating scanner sweep and tick halo. */
final class RingProgress extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
            head = new Paint(Paint.ANTI_ALIAS_FLAG), tick = new Paint(Paint.ANTI_ALIAS_FLAG),
            sweep = new Paint(Paint.ANTI_ALIAS_FLAG), big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Matrix mx = new Matrix();
    private SweepGradient arcShader, sweepShader;
    private float shown, target;
    private boolean active = true;
    private String sub = "";
    private final long t0 = System.nanoTime();

    RingProgress(Context c) {
        super(c);
        track.setStyle(Paint.Style.STROKE); arc.setStyle(Paint.Style.STROKE); arc.setStrokeCap(Paint.Cap.ROUND);
        tick.setStyle(Paint.Style.STROKE);
        big.setColor(Ui.TEXT); big.setTextAlign(Paint.Align.CENTER); big.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        small.setColor(Ui.TEXT2); small.setTextAlign(Paint.Align.CENTER); small.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        small.setLetterSpacing(0.2f);
    }

    void setProgress(float p) {
        target = Math.max(0f, Math.min(1f, p));
        ValueAnimator a = ValueAnimator.ofFloat(shown, target);
        a.setDuration(450);
        a.addUpdateListener(x -> shown = (float) x.getAnimatedValue());
        a.start();
    }

    void setSub(String s) { sub = s; }
    void setActive(boolean a) { active = a; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float s = Math.min(w, h), cx = w / 2f, cy = h / 2f, sw = s * 0.07f, r = s / 2f - s * 0.12f;
        oval.set(cx - r, cy - r, cx + r, cy + r);
        track.setStrokeWidth(sw); track.setColor(Ui.alpha(0xFFFFFFFF, 0.08f));
        arc.setStrokeWidth(sw);
        arcShader = new SweepGradient(cx, cy, new int[]{Ui.CYAN, Ui.VIOLET, Ui.MAGENTA, Ui.CYAN}, new float[]{0f, .45f, .85f, 1f});
        arc.setShader(arcShader);
        sweepShader = new SweepGradient(cx, cy, new int[]{0, 0, Ui.alpha(Ui.CYAN, 0.28f)}, new float[]{0f, .7f, 1f});
        sweep.setShader(sweepShader);
        tick.setStrokeWidth(Ui.dp(getContext(), 1.4f));
        big.setTextSize(s * 0.20f); small.setTextSize(s * 0.045f);
    }

    @Override protected void onDraw(Canvas c) {
        final float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, s = Math.min(w, h);
        final float t = (System.nanoTime() - t0) / 1e9f;

        // tick halo (slowly counter-rotating)
        c.save();
        c.rotate(-t * 6f, cx, cy);
        float outer = s / 2f - s * 0.02f, inner = outer - s * 0.025f;
        for (int i = 0; i < 72; i++) {
            double a = i * Math.PI * 2 / 72;
            boolean major = i % 6 == 0;
            tick.setColor(Ui.alpha(0xFFFFFFFF, major ? 0.30f : 0.10f));
            float in = major ? inner - s * 0.012f : inner;
            c.drawLine(cx + (float) Math.cos(a) * in, cy + (float) Math.sin(a) * in, cx + (float) Math.cos(a) * outer, cy + (float) Math.sin(a) * outer, tick);
        }
        c.restore();

        // scanner sweep
        if (active) {
            c.save();
            c.rotate(t * 120f, cx, cy);
            c.drawCircle(cx, cy, oval.width() / 2f - s * 0.05f, sweep);
            c.restore();
        }

        c.drawOval(oval, track);
        c.save();
        c.rotate(-90, cx, cy);
        float sweepDeg = 360f * shown;
        if (shown > 0.002f) c.drawArc(oval, 0, sweepDeg, false, arc);
        // glowing head
        double ang = Math.toRadians(sweepDeg);
        float hx = cx + (float) Math.cos(ang) * oval.width() / 2f, hy = cy + (float) Math.sin(ang) * oval.width() / 2f;
        float gr = s * 0.10f * (1f + 0.15f * (float) Math.sin(t * 5f));
        head.setShader(new RadialGradient(hx, hy, gr, new int[]{0xFFFFFFFF, Ui.alpha(Ui.CYAN, 0.55f), 0}, new float[]{0, .35f, 1}, Shader.TileMode.CLAMP));
        if (shown > 0.002f) c.drawCircle(hx, hy, gr, head);
        c.restore();

        String pct = String.format(Locale.US, "%d", Math.round(shown * 100f));
        c.drawText(pct + "%", cx, cy + big.getTextSize() * 0.28f, big);
        if (!sub.isEmpty()) c.drawText(sub.toUpperCase(), cx, cy + big.getTextSize() * 0.28f + s * 0.095f, small);
        postInvalidateOnAnimation();
    }
}
