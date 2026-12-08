package com.liquidlens.app;

import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Calendar;
import java.util.Locale;

/** Step 1 - reference image, keywords, discovery filters and engine settings (the script's prompts + argparse). */
final class HomeScreen implements MainActivity.Screen {
    private final MainActivity a;
    private final Context c;
    private final FrameLayout rootView;
    private ImageView preview;
    private TextView refStatus;
    private GlassCard refCard;
    private volatile boolean refOk;
    private EditText query, region, language, after, before, lat, lon, radius, apiKey;
    private GlassChip[] event, duration, height;
    private GlassChip geoChip;
    private LinearLayout geoBox;
    private LiquidSlider maxDisc, fps, workers, faceThr, inliers, ratio;
    private TextView maxDiscV, fpsV, workersV, faceThrV, inliersV, ratioV;

    HomeScreen(MainActivity activity) {
        a = activity; c = activity;
        rootView = new FrameLayout(c);
        build();
        restoreReference();
    }

    @Override public View view() { return rootView; }
    @Override public void onShow() { a.setStep(0); }
    @Override public void onHide() { save(); }
    @Override public boolean onBack() { return false; }

    // ------------------------------------------------------------------ layout

    private void build() {
        LinearLayout page = new LinearLayout(c);
        page.setOrientation(LinearLayout.VERTICAL);
        int side = Ui.dp(c, 18);
        page.setPadding(side, Ui.dp(c, 8), side, Ui.dp(c, 12));

        TextView hero = Ui.heading(c, "Find a face or object\nacross YouTube.", 29);
        hero.setLineSpacing(0, 1.08f);
        page.addView(hero, Ui.lp(c, -2, -2, 6, 6, 0, 4));
        page.addView(Ui.text(c, "Pick a reference, describe where to look, and the engine scans every video on your phone.", 13.5f, Ui.TEXT2),
                Ui.lp(c, -1, -2, 6, 0, 6, 16));

        // ---- 01 reference
        refCard = new GlassCard(c, Ui.CYAN, 24);
        refCard.addView(Ui.caption(c, "01  ·  Reference", Ui.CYAN));
        LinearLayout refRow = Ui.row(c);
        FrameLayout pv = new FrameLayout(c);
        preview = new ImageView(c);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable ph = new GradientDrawable();
        ph.setCornerRadius(Ui.dp(c, 18)); ph.setColor(Ui.alpha(0xFFFFFFFF, 0.06f));
        ph.setStroke(Ui.dp(c, 1.4f), Ui.alpha(Ui.CYAN, 0.55f), Ui.dp(c, 6), Ui.dp(c, 5));
        pv.setBackground(ph);
        TextView plus = Ui.text(c, "+", 38, Ui.alpha(Ui.CYAN, 0.8f));
        plus.setTypeface(android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL));
        pv.addView(plus, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        pv.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        pv.setClipToOutline(true);
        pv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(c, 18)); }
        });
        pv.setOnClickListener(v -> pickImage());
        refRow.addView(pv, new LinearLayout.LayoutParams(Ui.dp(c, 112), Ui.dp(c, 112)));
        LinearLayout side2 = new LinearLayout(c);
        side2.setOrientation(LinearLayout.VERTICAL);
        refStatus = Ui.text(c, "No image selected.\nA clear face or a distinctive object works best.", 13, Ui.TEXT2);
        side2.addView(refStatus, Ui.lp(c, -1, -2, 0, 0, 0, 6));
        NeonButton pick = new NeonButton(c, "Choose image", true);
        pick.setOnClickListener(v -> pickImage());
        side2.addView(pick, Ui.lp(c, -2, -2, -10, 0, 0, -10));
        refRow.addView(side2, new LinearLayout.LayoutParams(0, -2, 1f));
        ((LinearLayout.LayoutParams) side2.getLayoutParams()).leftMargin = Ui.dp(c, 16);
        refCard.addView(refRow, Ui.lp(c, -1, -2, 0, 12, 0, 0));
        page.addView(refCard, Ui.lp(c, -1, -2, 0, 0, 0, 14));

        // ---- 02 keywords
        GlassCard kw = new GlassCard(c, Ui.VIOLET, 24);
        kw.addView(Ui.caption(c, "02  ·  Search keywords", Ui.VIOLET));
        query = Ui.input(c, "e.g. wedding highlights, street food tour", a.prefs().getString("query", ""), Ui.T_TEXT);
        kw.addView(query, Ui.lp(c, -1, -2, 0, 12, 0, 0));
        page.addView(kw, Ui.lp(c, -1, -2, 0, 0, 0, 14));

        // ---- 03 filters
        GlassCard fl = new GlassCard(c, Ui.MAGENTA, 24);
        fl.addView(Ui.caption(c, "03  ·  Discovery filters", Ui.MAGENTA));
        fl.addView(Ui.text(c, "Leave a field blank to skip it.", 12, Ui.TEXT3), Ui.lp(c, -2, -2, 0, 6, 0, 8));

        LinearLayout rl = Ui.row(c);
        region = Ui.input(c, "IN, US, GB…", a.prefs().getString("region", "IN"), Ui.T_TEXT);
        language = Ui.input(c, "en, ta, hi…", a.prefs().getString("language", ""), Ui.T_TEXT);
        rl.addView(labeled("Country / region", region), new LinearLayout.LayoutParams(0, -2, 1f));
        rl.addView(labeled("Language", language), Ui.lp(c, 0, -2, 10, 0, 0, 0));
        ((LinearLayout.LayoutParams) rl.getChildAt(1).getLayoutParams()).weight = 1f;
        fl.addView(rl);

        LinearLayout dl = Ui.row(c);
        after = Ui.input(c, "YYYY-MM-DD", "", Ui.T_TEXT);
        before = Ui.input(c, "YYYY-MM-DD", "", Ui.T_TEXT);
        dl.addView(labeled("Published after", dateField(after)), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lpb = new LinearLayout.LayoutParams(0, -2, 1f);
        lpb.leftMargin = Ui.dp(c, 10);
        dl.addView(labeled("Published before", dateField(before)), lpb);
        fl.addView(dl);

        event = chipRow(new String[]{"Any", "Live", "Upcoming", "Completed"}, 0);
        fl.addView(labeled("Broadcast status", rowOf(event)));
        duration = chipRow(new String[]{"Any", "Short", "Medium", "Long"}, 0);
        fl.addView(labeled("Video duration", rowOf(duration)));
        TextView durHint = Ui.text(c, "Short ≤ 4 min · Medium 4–20 min · Long > 20 min", 11, Ui.TEXT3);
        fl.addView(durHint, Ui.lp(c, -2, -2, 0, 6, 0, 0));

        geoChip = new GlassChip(c, "Filter by filming coordinates", Ui.MAGENTA);
        geoBox = new LinearLayout(c);
        geoBox.setOrientation(LinearLayout.VERTICAL);
        geoBox.setVisibility(View.GONE);
        LinearLayout ll = Ui.row(c);
        lat = Ui.input(c, "Latitude", "", Ui.T_DECIMAL);
        lon = Ui.input(c, "Longitude", "", Ui.T_DECIMAL);
        ll.addView(lat, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lpl = new LinearLayout.LayoutParams(0, -2, 1f);
        lpl.leftMargin = Ui.dp(c, 10);
        ll.addView(lon, lpl);
        radius = Ui.input(c, "Radius, e.g. 25km", "25km", Ui.T_TEXT);
        geoBox.addView(ll, Ui.lp(c, -1, -2, 0, 10, 0, 0));
        geoBox.addView(radius, Ui.lp(c, -1, -2, 0, 10, 0, 0));
        geoBox.addView(Ui.text(c, "Coordinate filtering needs a YouTube Data API key.", 11, Ui.TEXT3), Ui.lp(c, -2, -2, 0, 6, 0, 0));
        geoChip.onPick = chip -> {
            TransitionManager.beginDelayedTransition((android.view.ViewGroup) rootView.getChildAt(0));
            boolean on = !chip.isChecked();
            chip.setChecked(on, true);
            geoBox.setVisibility(on ? View.VISIBLE : View.GONE);
        };
        fl.addView(geoChip, Ui.lp(c, -2, -2, 0, 14, 0, 0));
        fl.addView(geoBox);
        page.addView(fl, Ui.lp(c, -1, -2, 0, 0, 0, 14));

        // ---- 04 engine (collapsible)
        page.addView(buildEngineCard(), Ui.lp(c, -1, -2, 0, 0, 0, 14));

        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.addView(page);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        NeonButton go = new NeonButton(c, "Launch discovery");
        go.setOnClickListener(v -> launch());
        FrameLayout bar = new FrameLayout(c);
        bar.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), Ui.dp(c, 2));
        bar.addView(go, new FrameLayout.LayoutParams(-1, -2));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        rootView.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    private GlassCard buildEngineCard() {
        final GlassCard en = new GlassCard(c, Ui.LIME, 24);
        LinearLayout head = Ui.row(c);
        TextView cap = Ui.caption(c, "04  ·  Engine & API", Ui.LIME);
        final TextView chev = Ui.text(c, "＋", 18, Ui.LIME);
        head.addView(cap, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(chev);
        en.addView(head);
        final LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE);

        Model.Args d = Session.I.args;
        apiKey = Ui.input(c, "Optional — leave blank for direct search", Session.I.apiKey, Ui.T_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(labeled("YouTube Data API key", apiKey));
        body.addView(Ui.text(c, "Without a key the built-in extractor searches YouTube directly (the script's fallback mode).", 11, Ui.TEXT3), Ui.lp(c, -2, -2, 0, 6, 0, 0));

        maxDisc = new LiquidSlider(c, 1, 500, d.maxDiscovery, 1);
        maxDiscV = valueLabel();
        body.addView(sliderRow("Max discovery results", maxDisc, maxDiscV, v -> String.valueOf((int) v)));
        height = chipRow(new String[]{"144", "240", "360", "480", "720"}, 2);
        body.addView(labeled("Stream height (p)", rowOf(height)));
        fps = new LiquidSlider(c, 0.5, 10, d.sampleFps, 0.5);
        fpsV = valueLabel();
        body.addView(sliderRow("Frames analysed per second", fps, fpsV, v -> String.format(Locale.US, "%.1f", v)));
        workers = new LiquidSlider(c, 0, 12, d.workers, 1);
        workersV = valueLabel();
        body.addView(sliderRow("CPU workers (0 = auto)", workers, workersV, v -> v == 0 ? "AUTO" : String.valueOf((int) v)));
        faceThr = new LiquidSlider(c, 0.2, 0.8, d.faceThreshold, 0.005);
        faceThrV = valueLabel();
        body.addView(sliderRow("Face threshold", faceThr, faceThrV, v -> String.format(Locale.US, "%.3f", v)));
        inliers = new LiquidSlider(c, 6, 60, d.objectMinInliers, 1);
        inliersV = valueLabel();
        body.addView(sliderRow("Object min inliers", inliers, inliersV, v -> String.valueOf((int) v)));
        ratio = new LiquidSlider(c, 0.1, 0.9, d.objectMinInlierRatio, 0.01);
        ratioV = valueLabel();
        body.addView(sliderRow("Object min inlier ratio", ratio, ratioV, v -> String.format(Locale.US, "%.2f", v)));
        en.addView(body);

        en.setOnClickListener(v -> { });
        head.setOnClickListener(v -> {
            TransitionManager.beginDelayedTransition((android.view.ViewGroup) rootView.getChildAt(0));
            boolean open = body.getVisibility() != View.VISIBLE;
            body.setVisibility(open ? View.VISIBLE : View.GONE);
            chev.setText(open ? "－" : "＋");
        });
        return en;
    }

    private TextView valueLabel() {
        TextView t = Ui.mono(c, "", 12.5f, Ui.CYAN);
        return t;
    }

    private interface Fmt { String f(double v); }

    private View sliderRow(String label, final LiquidSlider s, final TextView val, final Fmt f) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = Ui.row(c);
        top.addView(Ui.text(c, label, 12.5f, Ui.TEXT2), new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(val);
        box.addView(top, Ui.lp(c, -1, -2, 2, 14, 2, 0));
        box.addView(s, new LinearLayout.LayoutParams(-1, -2));
        val.setText(f.f(s.getValue()));
        s.listener = (v, user) -> val.setText(f.f(v));
        return box;
    }

    private View labeled(String label, View control) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(Ui.text(c, label, 12, Ui.TEXT2), Ui.lp(c, -2, -2, 2, 12, 0, 6));
        l.addView(control, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    private View dateField(final EditText et) {
        FrameLayout f = new FrameLayout(c);
        f.addView(et, new FrameLayout.LayoutParams(-1, -2));
        TextView cal = Ui.text(c, "▦", 17, Ui.CYAN);
        cal.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        cal.setOnClickListener(v -> {
            Calendar cl = Calendar.getInstance();
            new DatePickerDialog(c, (dp, y, m, d) -> et.setText(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)),
                    cl.get(Calendar.YEAR), cl.get(Calendar.MONTH), cl.get(Calendar.DAY_OF_MONTH)).show();
        });
        f.addView(cal, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
        et.setPadding(Ui.dp(c, 14), Ui.dp(c, 13), Ui.dp(c, 40), Ui.dp(c, 13));
        et.setTextSize(13.5f);
        return f;
    }

    private GlassChip[] chipRow(String[] labels, int selected) {
        final GlassChip[] chips = new GlassChip[labels.length];
        for (int i = 0; i < labels.length; i++) {
            chips[i] = new GlassChip(c, labels[i]);
            chips[i].setChecked(i == selected, false);
            chips[i].onPick = picked -> { for (GlassChip x : chips) x.setChecked(x == picked, true); };
        }
        return chips;
    }

    private View rowOf(GlassChip[] chips) {
        LinearLayout r = new LinearLayout(c);
        for (int i = 0; i < chips.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) p.leftMargin = Ui.dp(c, 6);
            r.addView(chips[i], p);
        }
        return r;
    }

    private static String selected(GlassChip[] chips) {
        for (GlassChip x : chips) if (x.isChecked()) return x.getText().toString();
        return chips[0].getText().toString();
    }

    // ------------------------------------------------------------------ reference image

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        a.startActivityForResult(i, MainActivity.REQ_IMAGE);
    }

    @Override public void onImagePicked(final Uri uri) {
        refStatus.setText("Reading image…");
        refStatus.setTextColor(Ui.TEXT2);
        new Thread(() -> {
            try {
                Bitmap bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(), uri), (dec, info, src) -> {
                    dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int mx = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    if (mx > 1920) {
                        float s = 1920f / mx;
                        dec.setTargetSize(Math.round(info.getSize().getWidth() * s), Math.round(info.getSize().getHeight() * s));
                    }
                });
                File f = new File(c.getFilesDir(), "reference.jpg");
                try (FileOutputStream os = new FileOutputStream(f)) { bmp.compress(Bitmap.CompressFormat.JPEG, 95, os); }
                Session.I.refPath = f.getAbsolutePath();
                a.prefs().edit().putString("ref", f.getAbsolutePath()).apply();
                final Bitmap shown = bmp;
                rootView.post(() -> preview.setImageBitmap(shown));
                analyse(f);
            } catch (Throwable t) {
                refOk = false;
                final String m = "Could not open that image: " + t.getMessage();
                rootView.post(() -> { refStatus.setText(m); refStatus.setTextColor(Ui.RED); });
            }
        }, "ref-load").start();
    }

    private void restoreReference() {
        String p = a.prefs().getString("ref", "");
        final File f = new File(p);
        if (!p.isEmpty() && f.isFile()) {
            Session.I.refPath = p;
            preview.setImageBitmap(BitmapFactory.decodeFile(p));
            new Thread(() -> analyse(f), "ref-analyse").start();
        }
    }

    /** Runs the same enrolment the scan will use, so problems show up now instead of mid-scan. */
    private void analyse(File f) {
        rootView.post(() -> { refStatus.setText("Analysing with the on-device engine…"); refStatus.setTextColor(Ui.TEXT2); });
        try {
            FaceCore.Engine e = FaceCore.makeEngine(c);
            FaceCore.Ref r = FaceCore.enroll(f.getAbsolutePath(), e);
            refOk = true;
            final String msg = (r.faceFeature != null ? "✓ Face enrolled" + (r.faceCount > 1 ? " (largest of " + r.faceCount + ")" : "") : "No face found — object mode")
                    + "\n" + r.keypoints.length + " visual features";
            rootView.post(() -> { refStatus.setText(msg); refStatus.setTextColor(Ui.LIME); });
        } catch (Throwable t) {
            refOk = false;
            final String msg = "✕ " + (t.getMessage() != null ? t.getMessage() : t.toString());
            rootView.post(() -> { refStatus.setText(msg); refStatus.setTextColor(Ui.RED); });
        }
    }

    // ------------------------------------------------------------------ launch (= the script's prompts)

    private void save() {
        a.prefs().edit().putString("query", query.getText().toString()).putString("region", region.getText().toString())
                .putString("language", language.getText().toString()).apply();
        Session.I.apiKey = apiKey.getText().toString().trim();
    }

    private void launch() {
        Session s = Session.I;
        if (s.refPath.isEmpty() || !new File(s.refPath).isFile()) { a.flash("Choose a reference image first.", true); Ui.shake(refCard); return; }
        if (!refOk) { a.flash("The reference image needs a clear face or distinctive features.", true); Ui.shake(refCard); return; }
        String q = query.getText().toString().trim();
        if (q.isEmpty()) { a.flash("Search keywords cannot be blank.", true); Ui.shake(query); return; }
        try {
            s.filters = Discovery.buildFilters(region.getText().toString(), language.getText().toString(),
                    after.getText().toString(), before.getText().toString(),
                    selected(event), selected(duration), geoChip.isChecked(),
                    lat.getText().toString(), lon.getText().toString(), radius.getText().toString());
        } catch (IllegalArgumentException e) {
            a.flash(e.getMessage(), true);
            return;
        }
        s.query = q;
        save();
        Model.Args g = s.args;
        g.maxDiscovery = (int) maxDisc.getValue();
        g.streamHeight = Integer.parseInt(selected(height));
        g.sampleFps = fps.getValue();
        g.workers = (int) workers.getValue();
        g.faceThreshold = faceThr.getValue();
        g.objectMinInliers = (int) inliers.getValue();
        g.objectMinInlierRatio = ratio.getValue();
        a.show(new DiscoverScreen(a), true);
    }
}
