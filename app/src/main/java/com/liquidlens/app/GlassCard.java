package com.liquidlens.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;

/** Frosted liquid-glass panel: gradient body, specular rim, and a light that follows your touch. */
class GlassCard extends LinearLayout {
    private final RectF rect = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), tint = new Paint(Paint.ANTI_ALIAS_FLAG),
            stroke = new Paint(Paint.ANTI_ALIAS_FLAG), spec = new Paint(Paint.ANTI_ALIAS_FLAG), light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius, strokeW;
    private final int accent;
    private float lx, ly, lightA;
    private ValueAnimator fade;

    GlassCard(Context c) { this(c, Ui.CYAN, 22); }

    GlassCard(Context c, int accent, float radiusDp) {
        super(c);
        this.accent = accent;
        radius = Ui.dp(c, radiusDp);
        strokeW = Ui.dp(c, 1.2f);
        setOrientation(VERTICAL);
        setWillNotDraw(false);
        int p = Ui.dp(c, 18);
        setPadding(p, p, p, p);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(strokeW);
        spec.setStyle(Paint.Style.STROKE);
        spec.setStrokeWidth(Ui.dp(c, 1.4f));
        spec.setStrokeCap(Paint.Cap.ROUND);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        rect.set(strokeW / 2, strokeW / 2, w - strokeW / 2, h - strokeW / 2);
        fill.setShader(new LinearGradient(0, 0, w, h, new int[]{0x2BFFFFFF, 0x12FFFFFF, 0x0AFFFFFF}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
        tint.setShader(new RadialGradient(0, 0, Math.max(w, h) * 0.9f, Ui.alpha(accent, 0.20f), 0, Shader.TileMode.CLAMP));
        stroke.setShader(new LinearGradient(0, 0, w, h, new int[]{0xAAFFFFFF, 0x1FFFFFFF, Ui.alpha(accent, 0.45f)}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
        spec.setShader(new LinearGradient(radius, 0, w - radius, 0, new int[]{0, 0xA0FFFFFF, 0}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
    }

    @Override protected void dispatchDraw(Canvas c) {
        c.drawRoundRect(rect, radius, radius, fill);
        c.drawRoundRect(rect, radius, radius, tint);
        if (lightA > 0.01f) {
            float r = Ui.dp(getContext(), 170);
            light.setShader(new RadialGradient(lx, ly, r, new int[]{Ui.alpha(0xFFFFFFFF, 0.20f * lightA), Ui.alpha(accent, 0.07f * lightA), 0}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(lx, ly, r, light);
        }
        super.dispatchDraw(c);
        c.drawRoundRect(rect, radius, radius, stroke);
        float y = Ui.dp(getContext(), 1.5f);
        c.drawLine(radius, y, getWidth() - radius, y, spec);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                lx = e.getX(); ly = e.getY(); animateLight(1f); break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                animateLight(0f); break;
        }
        return super.dispatchTouchEvent(e);
    }

    private void animateLight(float to) {
        if (Math.abs(lightA - to) < 0.01f) { invalidate(); return; }
        if (fade != null) fade.cancel();
        fade = ValueAnimator.ofFloat(lightA, to);
        fade.setDuration(to > lightA ? 140 : 520);
        fade.addUpdateListener(a -> { lightA = (float) a.getAnimatedValue(); invalidate(); });
        fade.start();
    }
}
