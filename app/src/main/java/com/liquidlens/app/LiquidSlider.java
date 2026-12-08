package com.liquidlens.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/** Slider with a gel thumb that swells and stretches as you drag. */
final class LiquidSlider extends View {
    interface OnChange { void changed(double value, boolean fromUser); }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fillP = new Paint(Paint.ANTI_ALIAS_FLAG),
            thumb = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final double min, max, step;
    private double value;
    private float swell, stretch, lastX;
    OnChange listener;

    LiquidSlider(Context c, double min, double max, double value, double step) {
        super(c);
        this.min = min; this.max = max; this.step = step; this.value = value;
        setMinimumHeight(Ui.dp(c, 44));
    }

    double getValue() { return value; }

    void setValue(double v, boolean notify) {
        v = Math.max(min, Math.min(max, Math.round(v / step) * step));
        value = v;
        if (notify && listener != null) listener.changed(value, false);
        invalidate();
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(MeasureSpec.getSize(wSpec), Ui.dp(getContext(), 44));
    }

    private float frac() { return max <= min ? 0 : (float) ((value - min) / (max - min)); }

    @Override protected void onDraw(Canvas c) {
        float pad = Ui.dp(getContext(), 16), cy = getHeight() / 2f, th = Ui.dp(getContext(), 6);
        float x0 = pad, x1 = getWidth() - pad, tx = x0 + (x1 - x0) * frac();
        r.set(x0, cy - th / 2, x1, cy + th / 2);
        track.setColor(Ui.alpha(0xFFFFFFFF, 0.12f));
        c.drawRoundRect(r, th, th, track);
        r.set(x0, cy - th / 2, Math.max(tx, x0 + th), cy + th / 2);
        fillP.setShader(new LinearGradient(x0, 0, Math.max(x1, x0 + 1), 0, Ui.CYAN, Ui.VIOLET, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, th, th, fillP);

        float base = Ui.dp(getContext(), 11), rad = base * (1f + 0.35f * swell);
        float stretchX = rad * (1f + Math.min(0.9f, Math.abs(stretch) * 0.03f)), stretchY = rad * (1f - Math.min(0.25f, Math.abs(stretch) * 0.01f));
        halo.setShader(new RadialGradient(tx, cy, rad * 3f, Ui.alpha(Ui.CYAN, 0.45f * (0.4f + swell)), 0, Shader.TileMode.CLAMP));
        c.drawCircle(tx, cy, rad * 3f, halo);
        thumb.setShader(new RadialGradient(tx - rad * .3f, cy - rad * .35f, rad * 1.6f, new int[]{0xFFFFFFFF, 0xFFBFF6FF, Ui.CYAN}, new float[]{0, .35f, 1}, Shader.TileMode.CLAMP));
        r.set(tx - stretchX, cy - stretchY, tx + stretchX, cy + stretchY);
        c.drawOval(r, thumb);
        stretch *= 0.85f;
        if (Math.abs(stretch) > 0.05f) postInvalidateOnAnimation();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float pad = Ui.dp(getContext(), 16);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                lastX = e.getX();
                animSwell(1f);
            case MotionEvent.ACTION_MOVE: {
                float f = (e.getX() - pad) / Math.max(1, getWidth() - 2 * pad);
                f = Math.max(0f, Math.min(1f, f));
                double nv = min + f * (max - min);
                nv = Math.max(min, Math.min(max, Math.round(nv / step) * step));
                stretch = e.getX() - lastX; lastX = e.getX();
                if (nv != value) { value = nv; if (listener != null) listener.changed(value, true); }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                animSwell(0f);
                return true;
        }
        return super.onTouchEvent(e);
    }

    private void animSwell(float to) {
        ValueAnimator a = ValueAnimator.ofFloat(swell, to);
        a.setDuration(to > swell ? 160 : 420);
        a.setInterpolator(new OvershootInterpolator(2f));
        a.addUpdateListener(x -> { swell = (float) x.getAnimatedValue(); invalidate(); });
        a.start();
    }
}
