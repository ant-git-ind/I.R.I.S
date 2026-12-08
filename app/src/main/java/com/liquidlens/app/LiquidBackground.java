package com.liquidlens.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;

/** Living liquid backdrop: drifting light blobs, a dot lattice that bends around your finger, tap ripples. */
final class LiquidBackground extends View {
    private static final int N = 6;
    private final int[] cols = {Ui.CYAN, Ui.VIOLET, Ui.MAGENTA, Ui.BLUE, Ui.CYAN, Ui.VIOLET};
    private final float[] sx = {.23f, .17f, .29f, .13f, .31f, .19f}, sy = {.19f, .27f, .15f, .33f, .21f, .25f};
    private final float[] ph = {0f, 1.7f, 3.1f, 4.4f, 5.6f, 2.4f};
    private final RadialGradient[] shaders = new RadialGradient[N];
    private final Paint base = new Paint(), blob = new Paint(Paint.ANTI_ALIAS_FLAG), dots = new Paint(Paint.ANTI_ALIAS_FLAG),
            ring = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private final ArrayList<float[]> ripples = new ArrayList<>();
    private final long t0 = System.nanoTime();
    private float tx, ty, fx, fy, strength;
    private boolean touching;
    private long lastRipple;
    private float[] pts = new float[0];
    private float cell, intensity = 1f, targetIntensity = 1f;

    LiquidBackground(Context c) {
        super(c);
        blob.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        glow.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        dots.setStrokeCap(Paint.Cap.ROUND);
        ring.setStyle(Paint.Style.STROKE);
        cell = Ui.dp(c, 26);
        for (int i = 0; i < N; i++)
            shaders[i] = new RadialGradient(0, 0, 1, new int[]{Ui.alpha(cols[i], 0.50f), Ui.alpha(cols[i], 0.16f), 0}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP);
    }

    /** Called from the Activity so touches anywhere bend the liquid without being consumed. */
    void feed(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touching = true; tx = e.getX(); ty = e.getY();
                if (strength < 0.05f) { fx = tx; fy = ty; }
                ripple(tx, ty);
                break;
            case MotionEvent.ACTION_MOVE:
                tx = e.getX(); ty = e.getY();
                if (System.nanoTime() - lastRipple > 160_000_000L) ripple(tx, ty);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                break;
        }
    }

    /** Calm the scene while a scan runs (more battery, less distraction). */
    void setCalm(boolean calm) { targetIntensity = calm ? 0.55f : 1f; }

    private void ripple(float x, float y) {
        lastRipple = System.nanoTime();
        synchronized (ripples) {
            ripples.add(new float[]{x, y, lastRipple / 1e9f});
            if (ripples.size() > 8) ripples.remove(0);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        base.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF04050D, 0xFF0A0E26, 0xFF070A1A}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
        int cols = (int) (w / cell) + 2, rows = (int) (h / cell) + 2;
        pts = new float[cols * rows * 2];
    }

    @Override protected void onDraw(Canvas c) {
        final int w = getWidth(), h = getHeight();
        final float t = (System.nanoTime() - t0) / 1e9f;
        final float now = System.nanoTime() / 1e9f;
        c.drawRect(0, 0, w, h, base);
        intensity += (targetIntensity - intensity) * 0.04f;
        strength += ((touching ? 1f : 0f) - strength) * 0.07f;
        fx += (tx - fx) * 0.22f; fy += (ty - fy) * 0.22f;

        // blobs
        final float minSide = Math.min(w, h);
        for (int i = 0; i < N; i++) {
            float cx = w * (0.5f + 0.42f * (float) Math.sin(t * sx[i] + ph[i]));
            float cy = h * (0.5f + 0.44f * (float) Math.cos(t * sy[i] + ph[i] * 1.3f));
            float pull = strength * 0.20f / (1 + i * 0.35f);
            cx += (fx - cx) * pull; cy += (fy - cy) * pull;
            float r = minSide * (0.62f + 0.10f * (float) Math.sin(t * 0.5f + i)) * (0.85f + 0.15f * intensity);
            m.setScale(r, r); m.postTranslate(cx, cy);
            shaders[i].setLocalMatrix(m);
            blob.setShader(shaders[i]);
            blob.setAlpha((int) (255 * (0.55f + 0.45f * intensity)));
            c.drawCircle(cx, cy, r, blob);
        }

        // finger glow
        if (strength > 0.02f) {
            float gr = Ui.dp(getContext(), 150);
            glow.setShader(new RadialGradient(fx, fy, gr, new int[]{Ui.alpha(Ui.CYAN, 0.34f * strength), Ui.alpha(Ui.VIOLET, 0.12f * strength), 0}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(fx, fy, gr, glow);
        }

        // lattice that bends around the finger / ripples
        final int cols = (int) (w / cell) + 2;
        final int rows = (int) (h / cell) + 2;
        final float reach = Ui.dp(getContext(), 120), push = Ui.dp(getContext(), 15);
        int k = 0;
        synchronized (ripples) {
            for (int j = 0; j < rows; j++) {
                for (int i = 0; i < cols; i++) {
                    float x = i * cell, y = j * cell, dx = 0, dy = 0;
                    if (strength > 0.01f) {
                        float ddx = x - fx, ddy = y - fy, d2 = ddx * ddx + ddy * ddy;
                        float f = (float) Math.exp(-d2 / (2 * reach * reach)) * push * strength;
                        float d = (float) Math.sqrt(d2) + 0.001f;
                        dx += ddx / d * f; dy += ddy / d * f;
                    }
                    for (float[] rp : ripples) {
                        float age = now - rp[2];
                        if (age > 1.6f) continue;
                        float ddx = x - rp[0], ddy = y - rp[1];
                        float d = (float) Math.sqrt(ddx * ddx + ddy * ddy) + 0.001f;
                        float front = age * Ui.dp(getContext(), 260);
                        float band = (float) Math.exp(-Math.pow(d - front, 2) / (2 * Math.pow(Ui.dp(getContext(), 34), 2)));
                        float f = band * Ui.dp(getContext(), 9) * (1 - age / 1.6f);
                        dx += ddx / d * f; dy += ddy / d * f;
                    }
                    if (k + 1 < pts.length) { pts[k++] = x + dx; pts[k++] = y + dy; }
                }
            }
        }
        dots.setStrokeWidth(Ui.dp(getContext(), 1.6f));
        dots.setColor(Ui.alpha(0xFFFFFFFF, 0.10f * (0.6f + 0.4f * intensity)));
        c.drawPoints(pts, 0, k, dots);
        if (strength > 0.05f) {
            dots.setStrokeWidth(Ui.dp(getContext(), 2.4f));
            dots.setColor(Ui.alpha(Ui.CYAN, 0.55f * strength));
            for (int p = 0; p + 1 < k; p += 2) {
                float ddx = pts[p] - fx, ddy = pts[p + 1] - fy;
                if (ddx * ddx + ddy * ddy < reach * reach * 0.9f) c.drawPoint(pts[p], pts[p + 1], dots);
            }
        }

        // ripple rings
        synchronized (ripples) {
            for (int i = ripples.size() - 1; i >= 0; i--) {
                float[] rp = ripples.get(i);
                float age = now - rp[2];
                if (age > 1.6f) { ripples.remove(i); continue; }
                float a = 1 - age / 1.6f;
                ring.setStrokeWidth(Ui.dp(getContext(), 2));
                ring.setColor(Ui.alpha(Ui.CYAN, 0.38f * a));
                c.drawCircle(rp[0], rp[1], age * Ui.dp(getContext(), 260), ring);
                ring.setColor(Ui.alpha(Ui.MAGENTA, 0.22f * a));
                c.drawCircle(rp[0], rp[1], age * Ui.dp(getContext(), 190), ring);
            }
        }
        postInvalidateOnAnimation();
    }
}
