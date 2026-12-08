package com.liquidlens.app;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/** Pinch-to-zoom / pan / double-tap image viewer. */
final class ZoomImageView extends ImageView {
    private final Matrix m = new Matrix();
    private final float[] v = new float[9];
    private final ScaleGestureDetector sd;
    private final GestureDetector gd;
    private float minScale = 1f, lastX, lastY;
    private int lastCount;

    ZoomImageView(Context c) {
        super(c);
        setScaleType(ScaleType.MATRIX);
        sd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float cur = scale(), f = d.getScaleFactor();
                f = Math.max(minScale / cur, Math.min(f, 8f * minScale / cur));
                m.postScale(f, f, d.getFocusX(), d.getFocusY());
                clamp(); setImageMatrix(m);
                return true;
            }
        });
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                float target = scale() > minScale * 1.5f ? minScale : minScale * 3f;
                float f = target / scale();
                m.postScale(f, f, e.getX(), e.getY());
                clamp(); setImageMatrix(m);
                return true;
            }
        });
    }

    private float scale() { m.getValues(v); return v[Matrix.MSCALE_X]; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { fit(); }

    @Override public void setImageBitmap(android.graphics.Bitmap bm) { super.setImageBitmap(bm); fit(); }

    private void fit() {
        if (getDrawable() == null || getWidth() == 0) return;
        float dw = getDrawable().getIntrinsicWidth(), dh = getDrawable().getIntrinsicHeight();
        minScale = Math.min(getWidth() / dw, getHeight() / dh);
        m.reset();
        m.postScale(minScale, minScale);
        m.postTranslate((getWidth() - dw * minScale) / 2f, (getHeight() - dh * minScale) / 2f);
        setImageMatrix(m);
    }

    private void clamp() {
        if (getDrawable() == null) return;
        RectF r = new RectF(0, 0, getDrawable().getIntrinsicWidth(), getDrawable().getIntrinsicHeight());
        m.mapRect(r);
        float dx = 0, dy = 0;
        if (r.width() <= getWidth()) dx = (getWidth() - r.width()) / 2f - r.left;
        else if (r.left > 0) dx = -r.left; else if (r.right < getWidth()) dx = getWidth() - r.right;
        if (r.height() <= getHeight()) dy = (getHeight() - r.height()) / 2f - r.top;
        else if (r.top > 0) dy = -r.top; else if (r.bottom < getHeight()) dy = getHeight() - r.bottom;
        m.postTranslate(dx, dy);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        sd.onTouchEvent(e); gd.onTouchEvent(e);
        if (!sd.isInProgress() && scale() > minScale * 1.02f) getParent().requestDisallowInterceptTouchEvent(true);
        int count = e.getPointerCount();
        float x = 0, y = 0;
        for (int i = 0; i < count; i++) { x += e.getX(i); y += e.getY(i); }
        x /= count; y /= count;
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && count == lastCount && !sd.isInProgress()) {
            m.postTranslate(x - lastX, y - lastY);
            clamp(); setImageMatrix(m);
        }
        lastX = x; lastY = y; lastCount = count;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) lastCount = 0;
        return true;
    }
}
