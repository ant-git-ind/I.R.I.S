package com.liquidlens.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/** Step 2 - search YouTube, show how many links were found, choose how many to scan and images per video. */
final class DiscoverScreen implements MainActivity.Screen, Session.Listener {
    private final MainActivity a;
    private final Context c;
    private final FrameLayout rootView;
    private final LinearLayout content;
    private final FrameLayout bar;
    private final TextView logView;
    private boolean started;
    private GlassChip[] imgChips;

    DiscoverScreen(MainActivity activity) {
        a = activity; c = activity;
        rootView = new FrameLayout(c);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(c, 18), Ui.dp(c, 8), Ui.dp(c, 18), Ui.dp(c, 12));
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(content);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        bar = new FrameLayout(c);
        bar.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), Ui.dp(c, 2));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        rootView.addView(col, new FrameLayout.LayoutParams(-1, -1));
        logView = Ui.mono(c, "", 11.5f, Ui.TEXT2);
        showSearching();
    }

    @Override public View view() { return rootView; }

    @Override public void onShow() {
        a.setStep(1);
        Session.I.addListener(this);
        if (!started) { started = true; Session.I.startDiscovery(c); }
        else on(Session.DISCOVERY);
    }

    @Override public void onHide() { Session.I.removeListener(this); }

    @Override public boolean onBack() {
        a.show(new HomeScreen(a), false);
        return true;
    }

    @Override public void on(int what) {
        if (what == Session.LOG) {
            List<String> l = Session.I.logSnapshot();
            StringBuilder sb = new StringBuilder();
            for (int i = Math.max(0, l.size() - 6); i < l.size(); i++) sb.append(l.get(i)).append('\n');
            logView.setText(sb.toString().trim());
        } else if (what == Session.DISCOVERY && !Session.I.discovering) {
            if (!Session.I.discoveryError.isEmpty()) showError(Session.I.discoveryError);
            else if (Session.I.videos.isEmpty()) showEmpty();
            else showFound();
        }
    }

    // ------------------------------------------------------------------ states

    private void clear() { content.removeAllViews(); bar.removeAllViews(); }

    private void showSearching() {
        clear();
        Orb orb = new Orb(c);
        content.addView(orb, Ui.lp(c, -1, Ui.dp(c, 220), 0, 20, 0, 0));
        TextView t = Ui.heading(c, "Searching YouTube…", 24);
        t.setGravity(android.view.Gravity.CENTER);
        content.addView(t, Ui.lp(c, -1, -2, 0, 4, 0, 4));
        TextView q = Ui.text(c, "“" + Session.I.query + "”", 14, Ui.CYAN);
        q.setGravity(android.view.Gravity.CENTER);
        content.addView(q, Ui.lp(c, -1, -2, 0, 0, 0, 18));
        GlassCard g = new GlassCard(c, Ui.VIOLET, 20);
        g.addView(Ui.caption(c, "Discovery log", Ui.VIOLET));
        g.addView(logView, Ui.lp(c, -1, -2, 0, 10, 0, 0));
        content.addView(g, Ui.lp(c, -1, -2, 0, 0, 0, 0));
    }

    private void showError(String msg) {
        clear();
        GlassCard g = new GlassCard(c, Ui.RED, 22);
        g.addView(Ui.caption(c, "Search failed", Ui.RED));
        g.addView(Ui.text(c, msg, 14, Ui.TEXT), Ui.lp(c, -1, -2, 0, 10, 0, 0));
        content.addView(g, Ui.lp(c, -1, -2, 0, 24, 0, 0));
        NeonButton back = new NeonButton(c, "Back to filters");
        back.setOnClickListener(v -> onBack());
        bar.addView(back, new FrameLayout.LayoutParams(-1, -2));
    }

    private void showEmpty() {
        clear();
        GlassCard g = new GlassCard(c, Ui.AMBER, 22);
        g.addView(Ui.caption(c, "Video links found: 0", Ui.AMBER));
        g.addView(Ui.heading(c, "No videos matched those filters.", 20), Ui.lp(c, -1, -2, 0, 10, 0, 6));
        g.addView(Ui.text(c, "Try broader keywords, drop the date range, or set duration and broadcast status to Any.", 13.5f, Ui.TEXT2));
        content.addView(g, Ui.lp(c, -1, -2, 0, 24, 0, 0));
        NeonButton back = new NeonButton(c, "Adjust filters");
        back.setOnClickListener(v -> onBack());
        bar.addView(back, new FrameLayout.LayoutParams(-1, -2));
    }

    private void showFound() {
        clear();
        final Session s = Session.I;
        final int n = s.videos.size();

        content.addView(Ui.caption(c, "Video links found", Ui.CYAN), Ui.lp(c, -2, -2, 6, 6, 0, 0));
        final TextView big = Ui.text(c, "0", 64, Ui.TEXT);
        big.setTypeface(android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL));
        content.addView(big, Ui.lp(c, -2, -2, 4, 0, 0, 0));
        ValueAnimator cnt0 = ValueAnimator.ofInt(0, n);
        cnt0.setDuration(900);
        cnt0.addUpdateListener(x -> big.setText(String.valueOf(x.getAnimatedValue())));
        cnt0.start();
        content.addView(Ui.text(c, "Source · " + s.discoverySource, 12, Ui.TEXT3), Ui.lp(c, -2, -2, 6, 0, 0, 14));

        GlassCard sample = new GlassCard(c, Ui.VIOLET, 22);
        sample.addView(Ui.caption(c, "Sample links", Ui.VIOLET));
        for (int i = 0; i < Math.min(10, n); i++) {
            final Model.Video v = s.videos.get(i);
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.VERTICAL);
            TextView t = Ui.text(c, Util.clip(v.title, 100), 13.5f, Ui.TEXT);
            t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(t);
            String sub = (v.channel.isEmpty() ? "" : v.channel + "  ·  ") + v.url.replace("https://www.", "");
            TextView u = Ui.text(c, sub, 11, Ui.TEXT3);
            u.setSingleLine(true); u.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(u, Ui.lp(c, -1, -2, 0, 3, 0, 0));
            row.setOnClickListener(x -> c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(v.url))));
            sample.addView(row, Ui.lp(c, -1, -2, 0, 12, 0, 0));
        }
        if (n > 10) sample.addView(Ui.text(c, "+ " + (n - 10) + " more", 12, Ui.CYAN), Ui.lp(c, -2, -2, 0, 12, 0, 0));
        content.addView(sample, Ui.lp(c, -1, -2, 0, 0, 0, 14));

        GlassCard pick = new GlassCard(c, Ui.CYAN, 22);
        LinearLayout top = Ui.row(c);
        top.addView(Ui.caption(c, "Videos to scan", Ui.CYAN), new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView cnt = Ui.mono(c, "", 13, Ui.CYAN);
        top.addView(cnt);
        pick.addView(top);
        final LiquidSlider sl = new LiquidSlider(c, 1, Math.max(1, n), Math.max(1, Math.min(s.selectCount, n)), 1);
        cnt.setText(String.format(Locale.US, "%d / %d", (int) sl.getValue(), n));
        sl.listener = (v, user) -> { s.selectCount = (int) v; cnt.setText(String.format(Locale.US, "%d / %d", (int) v, n)); };
        s.selectCount = (int) sl.getValue();
        pick.addView(sl, Ui.lp(c, -1, -2, 0, 8, 0, 0));
        pick.addView(Ui.caption(c, "Images per video", Ui.CYAN), Ui.lp(c, -2, -2, 0, 14, 0, 8));
        imgChips = new GlassChip[6];
        LinearLayout r = new LinearLayout(c);
        for (int i = 0; i < 6; i++) {
            final GlassChip ch = new GlassChip(c, String.valueOf(i + 2));
            imgChips[i] = ch;
            ch.setChecked(i + 2 == s.args.imagesPerVideo, false);
            ch.onPick = p -> {
                for (GlassChip x : imgChips) x.setChecked(x == p, true);
                s.args.imagesPerVideo = Integer.parseInt(p.getText().toString());
            };
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) p.leftMargin = Ui.dp(c, 6);
            r.addView(ch, p);
        }
        pick.addView(r);
        int w = s.args.workers == 0 ? Math.min(6, Math.max(2, Runtime.getRuntime().availableProcessors() / 2)) : s.args.workers;
        pick.addView(Ui.text(c, String.format(Locale.US, "Balanced settings: %d CPU workers · %s analysed frames/sec · %dp stream",
                w, s.args.sampleFps == Math.rint(s.args.sampleFps) ? String.valueOf((long) s.args.sampleFps) : String.valueOf(s.args.sampleFps),
                s.args.streamHeight), 11.5f, Ui.TEXT3), Ui.lp(c, -1, -2, 0, 14, 0, 0));
        content.addView(pick, Ui.lp(c, -1, -2, 0, 0, 0, 8));

        NeonButton go = new NeonButton(c, "Start balanced scan");
        go.setOnClickListener(v -> { s.startScan(c); a.show(new ScanScreen(a), true); });
        bar.addView(go, new FrameLayout.LayoutParams(-1, -2));
    }

    /** Pulsing discovery orb. */
    private static final class Orb extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final long t0 = System.nanoTime();
        Orb(Context c) { super(c); p.setStyle(Paint.Style.STROKE); }
        @Override protected void onDraw(Canvas cv) {
            float t = (System.nanoTime() - t0) / 1e9f, cx = getWidth() / 2f, cy = getHeight() / 2f, base = Math.min(cx, cy);
            for (int i = 0; i < 4; i++) {
                float ph = ((t * 0.5f) + i * 0.25f) % 1f;
                p.setStrokeWidth(Ui.dp(getContext(), 2));
                p.setColor(Ui.alpha(Ui.mix(Ui.CYAN, Ui.MAGENTA, ph), (1 - ph) * 0.8f));
                cv.drawCircle(cx, cy, base * (0.25f + 0.75f * ph), p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(cx, cy, base * 0.3f, new int[]{0xFFFFFFFF, Ui.CYAN, 0}, new float[]{0, .4f, 1}, android.graphics.Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, base * (0.26f + 0.03f * (float) Math.sin(t * 4)), p);
            p.setShader(null); p.setStyle(Paint.Style.STROKE);
            postInvalidateOnAnimation();
        }
    }
}
