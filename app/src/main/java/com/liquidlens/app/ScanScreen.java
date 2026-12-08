package com.liquidlens.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/** Step 3 - live scan: radar ring, stats, queue bar and a terminal-style log (the script's progress output). */
final class ScanScreen implements MainActivity.Screen, Session.Listener {
    private final MainActivity a;
    private final Context c;
    private final FrameLayout rootView;
    private final RingProgress ring;
    private final TextView videoLbl, titleLbl, frames, face, obj, rate, elapsed, eta, queueLbl, console;
    private final Bar bar;
    private final ScrollView consoleScroll;
    private final NeonButton stop;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean logDirty, leaving;

    ScanScreen(MainActivity activity) {
        a = activity; c = activity;
        rootView = new FrameLayout(c);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout page = new LinearLayout(c);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(c, 18), Ui.dp(c, 4), Ui.dp(c, 18), Ui.dp(c, 8));
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(page);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        videoLbl = Ui.caption(c, "Video 0 / 0", Ui.CYAN);
        videoLbl.setGravity(Gravity.CENTER);
        page.addView(videoLbl, Ui.lp(c, -1, -2, 0, 4, 0, 4));
        titleLbl = Ui.text(c, "Preparing engine…", 15, Ui.TEXT);
        titleLbl.setGravity(Gravity.CENTER); titleLbl.setMaxLines(2);
        titleLbl.setEllipsize(android.text.TextUtils.TruncateAt.END);
        page.addView(titleLbl, Ui.lp(c, -1, -2, 10, 0, 10, 4));

        ring = new RingProgress(c);
        ring.setSub("analysed");
        page.addView(ring, Ui.lp(c, Ui.dp(c, 250), Ui.dp(c, 250), 0, 0, 0, 0));
        ((LinearLayout.LayoutParams) ring.getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;

        GlassCard stats = new GlassCard(c, Ui.VIOLET, 22);
        LinearLayout r1 = Ui.row(c), r2 = Ui.row(c);
        frames = stat(r1, "Frames"); face = stat(r1, "Face hits"); obj = stat(r1, "Object hits");
        rate = stat(r2, "Frames/s"); elapsed = stat(r2, "Elapsed"); eta = stat(r2, "ETA");
        stats.addView(r1);
        stats.addView(r2, Ui.lp(c, -1, -2, 0, 16, 0, 0));
        page.addView(stats, Ui.lp(c, -1, -2, 0, 0, 0, 12));

        GlassCard q = new GlassCard(c, Ui.CYAN, 22);
        LinearLayout qt = Ui.row(c);
        qt.addView(Ui.caption(c, "Queue", Ui.CYAN), new LinearLayout.LayoutParams(0, -2, 1f));
        queueLbl = Ui.mono(c, "0 / 0", 12.5f, Ui.TEXT2);
        qt.addView(queueLbl);
        q.addView(qt);
        bar = new Bar(c);
        q.addView(bar, Ui.lp(c, -1, Ui.dp(c, 10), 0, 12, 0, 0));
        page.addView(q, Ui.lp(c, -1, -2, 0, 0, 0, 12));

        GlassCard term = new GlassCard(c, Ui.LIME, 22);
        term.addView(Ui.caption(c, "Live log", Ui.LIME));
        console = Ui.mono(c, "", 10.5f, Ui.alpha(Ui.LIME, 0.9f));
        console.setLineSpacing(0, 1.1f);
        consoleScroll = new ScrollView(c);
        consoleScroll.addView(console);
        term.addView(consoleScroll, Ui.lp(c, -1, Ui.dp(c, 170), 0, 10, 0, 0));
        page.addView(term, Ui.lp(c, -1, -2, 0, 0, 0, 4));

        stop = new NeonButton(c, "Stop scan", true, Ui.RED, Ui.MAGENTA);
        stop.setOnClickListener(v -> confirmStop());
        FrameLayout bottom = new FrameLayout(c);
        bottom.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), Ui.dp(c, 2));
        bottom.addView(stop, new FrameLayout.LayoutParams(-1, -2));
        col.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        rootView.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    private TextView stat(LinearLayout row, String label) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView v = Ui.text(c, "0", 20, Ui.TEXT);
        v.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        box.addView(v);
        box.addView(Ui.caption(c, label, Ui.TEXT3), Ui.lp(c, -2, -2, 0, 4, 0, 0));
        ((TextView) box.getChildAt(1)).setTextSize(8.5f);
        row.addView(box, new LinearLayout.LayoutParams(0, -2, 1f));
        return v;
    }

    @Override public View view() { return rootView; }

    @Override public void onShow() {
        a.setStep(2);
        Session.I.addListener(this);
        refresh();
        if (Session.I.finished && !leaving) goResults();
    }

    @Override public void onHide() { Session.I.removeListener(this); }

    @Override public boolean onBack() { confirmStop(); return true; }

    private void confirmStop() {
        if (!Session.I.scanning) { goResults(); return; }
        new AlertDialog.Builder(c)
                .setTitle("Stop the scan?")
                .setMessage("Videos already finished keep their screenshots.")
                .setPositiveButton("Stop", (d, w) -> { Session.I.cancelScan(); stop.setEnabled(false); })
                .setNegativeButton("Keep scanning", null).show();
    }

    private void goResults() {
        if (leaving) return;
        leaving = true;
        h.postDelayed(() -> a.show(new ResultsScreen(a), true), 700);
    }

    @Override public void on(int what) {
        switch (what) {
            case Session.LOG:
                if (!logDirty) { logDirty = true; h.postDelayed(this::drawLog, 250); }
                break;
            case Session.FINISHED:
                ring.setActive(false); ring.setProgress(1f);
                drawLog();
                goResults();
                break;
            default: refresh();
        }
    }

    private void drawLog() {
        logDirty = false;
        List<String> l = Session.I.logSnapshot();
        StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, l.size() - 70); i < l.size(); i++) sb.append(l.get(i)).append('\n');
        console.setText(sb.toString());
        consoleScroll.post(() -> consoleScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void refresh() {
        Session s = Session.I;
        videoLbl.setText(String.format(Locale.US, "VIDEO %d / %d", s.curIndex, s.curTotal));
        if (s.curVideo != null) titleLbl.setText(s.curVideo.title);
        float p = s.totalFrames > 0 ? Math.min(1f, s.doneFrames / (float) s.totalFrames) : 0f;
        ring.setProgress(p);
        frames.setText(String.format(Locale.US, "%,d", s.doneFrames));
        face.setText(String.valueOf(s.faceHits));
        obj.setText(String.valueOf(s.objectHits));
        rate.setText(String.format(Locale.US, "%.1f", s.rate));
        elapsed.setText(Util.fmtTime(s.elapsed));
        eta.setText(Util.fmtTime(s.eta));
        int done = s.results.size();
        queueLbl.setText(String.format(Locale.US, "%d / %d  ·  ETA %s", done, s.curTotal, Util.fmtTime(s.queueRemaining)));
        bar.set(s.curTotal == 0 ? 0 : (done + p) / s.curTotal);
        drawLog();
    }

    /** Liquid queue bar with a travelling shimmer. */
    private static final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float shown, target;
        Bar(Context c) { super(c); }
        void set(float t) { target = Math.max(0, Math.min(1, t)); invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            shown += (target - shown) * 0.08f;
            float h = getHeight(), w = getWidth(), t = (System.nanoTime() / 1_000_000_000f) % 2f / 2f;
            p.setShader(null); p.setColor(Ui.alpha(0xFFFFFFFF, 0.10f));
            r.set(0, 0, w, h); cv.drawRoundRect(r, h, h, p);
            float fw = Math.max(h, w * shown);
            r.set(0, 0, fw, h);
            p.setShader(new LinearGradient(0, 0, Math.max(w, 1), 0, Ui.CYAN, Ui.MAGENTA, Shader.TileMode.CLAMP));
            cv.drawRoundRect(r, h, h, p);
            float sx = (fw + h * 4) * t - h * 2;
            p.setShader(new LinearGradient(sx - h * 2, 0, sx + h * 2, 0, new int[]{0, 0x66FFFFFF, 0}, null, Shader.TileMode.CLAMP));
            cv.save(); cv.clipRect(r); cv.drawRoundRect(r, h, h, p); cv.restore();
            if (Math.abs(target - shown) > 0.001f || true) postInvalidateOnAnimation();
        }
    }
}
