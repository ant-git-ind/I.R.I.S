package com.liquidlens.app;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Step 4 - the best screenshots per video, with zoom viewer, open-at-timestamp, save and share. */
final class ResultsScreen implements MainActivity.Screen {
    private static final ExecutorService LOADER = Executors.newFixedThreadPool(2);
    private final MainActivity a;
    private final Context c;
    private final FrameLayout rootView;

    ResultsScreen(MainActivity activity) {
        a = activity; c = activity;
        rootView = new FrameLayout(c);
        build();
    }

    @Override public View view() { return rootView; }
    @Override public void onShow() { a.setStep(3); }
    @Override public void onHide() { }
    @Override public boolean onBack() { newSearch(); return true; }

    private void newSearch() {
        Session.I.resetScan();
        a.show(new HomeScreen(a), false);
    }

    private void build() {
        final Session s = Session.I;
        int withImages = 0, images = 0, failed = 0;
        for (Model.VideoResult r : s.results) {
            if (r.images > 0) withImages++;
            images += r.images;
            if (!r.error.isEmpty()) failed++;
        }

        LinearLayout page = new LinearLayout(c);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(c, 18), Ui.dp(c, 4), Ui.dp(c, 18), Ui.dp(c, 10));

        page.addView(Ui.heading(c, s.cancelled ? "Scan stopped." : "Scan complete.", 28), Ui.lp(c, -2, -2, 6, 4, 0, 12));

        GlassCard sum = new GlassCard(c, Ui.LIME, 22);
        LinearLayout row = Ui.row(c);
        stat(row, String.valueOf(s.results.size()), "Scanned");
        stat(row, String.valueOf(withImages), "With matches");
        stat(row, String.valueOf(images), "Images");
        stat(row, Util.fmtTime(s.totalSeconds), "Total time");
        sum.addView(row);
        if (failed > 0) sum.addView(Ui.text(c, failed + " video(s) could not be scanned — see their cards below.", 12, Ui.AMBER), Ui.lp(c, -1, -2, 0, 12, 0, 0));
        page.addView(sum, Ui.lp(c, -1, -2, 0, 0, 0, 14));

        for (Model.VideoResult r : s.results) page.addView(videoCard(r), Ui.lp(c, -1, -2, 0, 0, 0, 12));

        if (s.results.isEmpty())
            page.addView(Ui.text(c, "No videos were completed.", 14, Ui.TEXT2), Ui.lp(c, -2, -2, 6, 10, 0, 0));
        page.addView(Ui.text(c, "Files: " + new File(s.summaryPath.isEmpty() ? "output/trial" : s.summaryPath).getParent(), 10.5f, Ui.TEXT3),
                Ui.lp(c, -1, -2, 6, 4, 6, 0));

        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(page);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bar = new LinearLayout(c);
        bar.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), Ui.dp(c, 2));
        NeonButton save = new NeonButton(c, "Save all", true);
        save.setOnClickListener(v -> saveAll());
        NeonButton share = new NeonButton(c, "Share", true, Ui.VIOLET, Ui.MAGENTA);
        share.setOnClickListener(v -> shareSummary());
        NeonButton again = new NeonButton(c, "New search");
        again.setOnClickListener(v -> newSearch());
        bar.addView(save, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(share, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(again, new LinearLayout.LayoutParams(0, -2, 1.25f));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        rootView.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    private void stat(LinearLayout row, String value, String label) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView v = Ui.text(c, value, 20, Ui.TEXT);
        v.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        box.addView(v);
        TextView l = Ui.caption(c, label, Ui.TEXT3);
        l.setTextSize(8.5f);
        box.addView(l, Ui.lp(c, -2, -2, 0, 4, 0, 0));
        row.addView(box, new LinearLayout.LayoutParams(0, -2, 1f));
    }

    private View videoCard(final Model.VideoResult r) {
        GlassCard card = new GlassCard(c, r.error.isEmpty() ? (r.images > 0 ? Ui.CYAN : Ui.VIOLET) : Ui.RED, 22);
        TextView t = Ui.text(c, r.title, 14.5f, Ui.TEXT);
        t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(t);
        if (!r.error.isEmpty()) {
            card.addView(Ui.text(c, Util.clip(r.error, 220), 12, Ui.RED), Ui.lp(c, -1, -2, 0, 8, 0, 0));
            return card;
        }
        card.addView(Ui.mono(c, String.format(Locale.US, "%,d frames · face %d · object %d · %s",
                r.frames, r.faceFrames, r.objectFrames, Util.fmtTime(r.elapsed)), 10.5f, Ui.TEXT3), Ui.lp(c, -1, -2, 0, 5, 0, 0));
        if (r.shots.isEmpty()) {
            card.addView(Ui.text(c, "No matches in this video.", 13, Ui.TEXT2), Ui.lp(c, -1, -2, 0, 12, 0, 0));
            return card;
        }
        LinearLayout strip = new LinearLayout(c);
        for (final Model.Shot sh : r.shots) {
            FrameLayout cell = new FrameLayout(c);
            final ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(Ui.alpha(0xFFFFFFFF, 0.06f));
            cell.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            boolean face = sh.matchType.equals("face");
            TextView badge = Ui.text(c, (face ? "FACE " : "OBJ ") + sh.timestamp, 9.5f, 0xFF04101F);
            badge.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
            badge.setPadding(Ui.dp(c, 7), Ui.dp(c, 3), Ui.dp(c, 7), Ui.dp(c, 3));
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(Ui.dp(c, 8)); g.setColor(face ? Ui.CYAN : Ui.MAGENTA);
            badge.setBackground(g);
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            bp.setMargins(Ui.dp(c, 6), 0, 0, Ui.dp(c, 6));
            cell.addView(badge, bp);
            cell.setClipToOutline(true);
            cell.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(c, 14)); }
            });
            cell.setOnClickListener(v -> viewer(r, sh));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(c, 150), Ui.dp(c, 100));
            p.rightMargin = Ui.dp(c, 8);
            strip.addView(cell, p);
            LOADER.execute(() -> {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2;
                final Bitmap b = BitmapFactory.decodeFile(sh.image, o);
                if (b != null) iv.post(() -> { iv.setImageBitmap(b); iv.setAlpha(0f); iv.animate().alpha(1f).setDuration(350).start(); });
            });
        }
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(strip);
        card.addView(hs, Ui.lp(c, -1, -2, 0, 12, 0, 0));
        return card;
    }

    // ------------------------------------------------------------------ viewer

    private void viewer(final Model.VideoResult r, final Model.Shot sh) {
        final Dialog d = new Dialog(c, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout f = new FrameLayout(c);
        f.setBackgroundColor(0xFF020308);
        ZoomImageView z = new ZoomImageView(c);
        Bitmap b = BitmapFactory.decodeFile(sh.image);
        if (b != null) z.setImageBitmap(b);
        f.addView(z, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(Ui.dp(c, 20), Ui.dp(c, 40), Ui.dp(c, 20), Ui.dp(c, 12));
        top.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xCC000000, 0}));
        TextView t = Ui.text(c, r.title, 14, Ui.TEXT);
        t.setMaxLines(2);
        top.addView(t);
        top.addView(Ui.mono(c, String.format(Locale.US, "%s · %s · score %.3f · sharpness %.0f",
                sh.matchType.toUpperCase(), sh.timestamp, sh.score, sh.sharpness), 11, Ui.CYAN), Ui.lp(c, -2, -2, 0, 4, 0, 0));
        f.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bar = new LinearLayout(c);
        bar.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 28));
        NeonButton open = new NeonButton(c, "Open @ " + sh.timestamp);
        open.setOnClickListener(v -> c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.url + "&t=" + (int) sh.seconds + "s"))));
        NeonButton save = new NeonButton(c, "Save", true);
        save.setOnClickListener(v -> a.flash(Gallery.save(c, new File(sh.image), r.id) != null ? "Saved to Pictures/LiquidLens" : "Could not save image", false));
        NeonButton share = new NeonButton(c, "Share", true, Ui.VIOLET, Ui.MAGENTA);
        share.setOnClickListener(v -> {
            Uri u = Gallery.save(c, new File(sh.image), r.id);
            if (u == null) return;
            Intent i = new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u)
                    .putExtra(Intent.EXTRA_TEXT, r.title + " @ " + sh.timestamp + "\n" + r.url + "&t=" + (int) sh.seconds + "s")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(Intent.createChooser(i, "Share match"));
        });
        bar.addView(open, new LinearLayout.LayoutParams(0, -2, 1.6f));
        bar.addView(save, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(share, new LinearLayout.LayoutParams(0, -2, 1f));
        f.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        d.setContentView(f);
        d.show();
    }

    // ------------------------------------------------------------------ actions

    private void saveAll() {
        a.flash("Saving screenshots to the gallery…", false);
        new Thread(() -> {
            int n = 0;
            for (Model.VideoResult r : Session.I.results)
                for (Model.Shot sh : r.shots) if (Gallery.save(c, new File(sh.image), r.id) != null) n++;
            final int saved = n;
            rootView.post(() -> a.flash(saved + " image(s) saved to Pictures/LiquidLens", false));
        }).start();
    }

    private void shareSummary() {
        StringBuilder sb = new StringBuilder("LiquidLens results for “" + Session.I.query + "”\n");
        for (Model.VideoResult r : Session.I.results) {
            if (r.shots.isEmpty()) continue;
            sb.append('\n').append(r.title).append('\n');
            for (Model.Shot sh : r.shots)
                sb.append("  ").append(sh.matchType).append(' ').append(sh.timestamp).append("  ").append(r.url).append("&t=").append((int) sh.seconds).append("s\n");
        }
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sb.toString());
        c.startActivity(Intent.createChooser(i, "Share results"));
    }
}
