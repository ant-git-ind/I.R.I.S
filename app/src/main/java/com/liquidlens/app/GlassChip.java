package com.liquidlens.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

/** Selectable pill; the selection floods in like liquid. */
class GlassChip extends TextView {
    interface OnPick { void picked(GlassChip chip); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int accent;
    private float t;           // 0 = idle, 1 = selected
    private boolean checked;
    OnPick onPick;

    GlassChip(Context c, String label) { this(c, label, Ui.CYAN); }

    GlassChip(Context c, String label, int accent) {
        super(c);
        this.accent = accent;
        setText(label);
        setGravity(Gravity.CENTER);
        setTextSize(13);
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setPadding(Ui.dp(c, 14), Ui.dp(c, 9), Ui.dp(c, 14), Ui.dp(c, 9));
        setTextColor(Ui.TEXT2);
        setClickable(true);
    }

    boolean isChecked() { return checked; }

    void setChecked(boolean v, boolean animate) {
        if (checked == v && animate) return;
        checked = v;
        setTextColor(v ? Ui.TEXT : Ui.TEXT2);
        if (!animate) { t = v ? 1 : 0; invalidate(); return; }
        ValueAnimator a = ValueAnimator.ofFloat(t, v ? 1f : 0f);
        a.setDuration(320);
        a.setInterpolator(new OvershootInterpolator(1.4f));
        a.addUpdateListener(x -> { t = Math.max(0f, Math.min(1f, (float) x.getAnimatedValue())); invalidate(); });
        a.start();
    }

    @Override protected void onDraw(Canvas c) {
        r.set(Ui.dp(getContext(), 1), Ui.dp(getContext(), 1), getWidth() - Ui.dp(getContext(), 1), getHeight() - Ui.dp(getContext(), 1));
        float rad = r.height() / 2;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.alpha(0xFFFFFFFF, 0.07f));
        c.drawRoundRect(r, rad, rad, p);
        if (t > 0.01f) {
            // liquid fill expanding from the left edge
            c.save();
            c.clipRect(r.left, r.top, r.left + r.width() * t, r.bottom);
            p.setColor(Ui.alpha(accent, 0.30f));
            c.drawRoundRect(r, rad, rad, p);
            c.restore();
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(getContext(), checked ? 1.6f : 1f));
        p.setColor(checked ? accent : Ui.alpha(0xFFFFFFFF, 0.18f));
        c.drawRoundRect(r, rad, rad, p);
        super.onDraw(c);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: animate().scaleX(.94f).scaleY(.94f).setDuration(90).start(); return true;
            case MotionEvent.ACTION_UP:
                animate().scaleX(1f).scaleY(1f).setInterpolator(new OvershootInterpolator(3f)).setDuration(300).start();
                if (onPick != null) onPick.picked(this);
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL: animate().scaleX(1f).scaleY(1f).setDuration(150).start(); return true;
        }
        return true;
    }
}
