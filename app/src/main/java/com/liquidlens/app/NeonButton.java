package com.liquidlens.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

/** Glowing pill button with a liquid ripple that expands from the exact touch point. */
class NeonButton extends TextView {
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), gloss = new Paint(Paint.ANTI_ALIAS_FLAG),
            edge = new Paint(Paint.ANTI_ALIAS_FLAG), wave = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pill = new RectF();
    private final Path clip = new Path();
    private final boolean ghost;
    private final int c1, c2;
    private final float pad;
    private float rx, ry, rt = 1f;
    private ValueAnimator rippleAnim;

    NeonButton(Context c, String label) { this(c, label, false, Ui.CYAN, 0xFF8B7CFF); }

    NeonButton(Context c, String label, boolean ghost) { this(c, label, ghost, Ui.CYAN, 0xFF8B7CFF); }

    NeonButton(Context c, String label, boolean ghost, int c1, int c2) {
        super(c);
        this.ghost = ghost; this.c1 = c1; this.c2 = c2;
        pad = Ui.dp(c, 10);
        setText(label.toUpperCase());
        setGravity(Gravity.CENTER);
        setTextSize(14);
        setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        setLetterSpacing(0.16f);
        setTextColor(ghost ? Ui.TEXT : 0xFF04101F);
        setPadding((int) (pad + Ui.dp(c, 22)), (int) (pad + Ui.dp(c, 15)), (int) (pad + Ui.dp(c, 22)), (int) (pad + Ui.dp(c, 15)));
        setClickable(true);
        setBackground(null);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Ui.dp(c, 1.2f));
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // reliable glow (shadow layer) on every GPU
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        pill.set(pad, pad, w - pad, h - pad);
        float r = pill.height() / 2;
        clip.reset(); clip.addRoundRect(pill, r, r, Path.Direction.CW);
        if (ghost) {
            body.setShader(new LinearGradient(0, pill.top, 0, pill.bottom, 0x24FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP));
            edge.setShader(new LinearGradient(pill.left, 0, pill.right, 0, Ui.alpha(c1, 0.8f), Ui.alpha(c2, 0.8f), Shader.TileMode.CLAMP));
        } else {
            body.setShader(new LinearGradient(pill.left, 0, pill.right, 0, c1, c2, Shader.TileMode.CLAMP));
            body.setShadowLayer(pad * 1.2f, 0, pad * 0.25f, Ui.alpha(c1, 0.55f));
        }
        gloss.setShader(new LinearGradient(0, pill.top, 0, pill.centerY(), 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas c) {
        float r = pill.height() / 2;
        c.drawRoundRect(pill, r, r, body);
        c.save();
        c.clipPath(clip);
        if (!ghost) c.drawRect(pill.left, pill.top, pill.right, pill.centerY(), gloss);
        if (rt < 1f) {
            float maxR = (float) Math.hypot(pill.width(), pill.height());
            wave.setColor(Ui.alpha(0xFFFFFFFF, (1 - rt) * (ghost ? 0.25f : 0.45f)));
            c.drawCircle(rx, ry, maxR * rt, wave);
        }
        c.restore();
        if (ghost) c.drawRoundRect(pill, r, r, edge);
        super.onDraw(c);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                rx = e.getX(); ry = e.getY();
                animate().scaleX(0.95f).scaleY(0.95f).setDuration(110).start();
                if (rippleAnim != null) rippleAnim.cancel();
                rippleAnim = ValueAnimator.ofFloat(0f, 1f);
                rippleAnim.setDuration(650);
                rippleAnim.addUpdateListener(a -> { rt = (float) a.getAnimatedValue(); invalidate(); });
                rippleAnim.start();
                return true;
            case MotionEvent.ACTION_UP:
                animate().scaleX(1f).scaleY(1f).setInterpolator(new OvershootInterpolator(3f)).setDuration(380).start();
                if (e.getX() >= 0 && e.getX() <= getWidth() && e.getY() >= 0 && e.getY() <= getHeight()) performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                animate().scaleX(1f).scaleY(1f).setDuration(200).start();
                return true;
        }
        return true;
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.38f);
    }
}
