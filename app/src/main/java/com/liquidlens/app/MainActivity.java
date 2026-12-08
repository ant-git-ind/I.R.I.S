package com.liquidlens.app;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Single-activity shell: liquid background, header, step bar and animated screen transitions. */
public class MainActivity extends Activity {
    static final int REQ_IMAGE = 41;

    interface Screen {
        View view();
        void onShow();
        void onHide();
        boolean onBack();                         // return true if handled
        default void onImagePicked(Uri uri) { }
    }

    LiquidBackground bg;
    private FrameLayout stage, root;
    private LinearLayout column;
    private StepBar steps;
    private Screen current;
    private TextView snack;
    private SharedPreferences prefs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("liquidlens", MODE_PRIVATE);
        Session.I.apiKey = prefs.getString("apiKey", "");
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);

        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        root = new FrameLayout(this);
        bg = new LiquidBackground(this);
        root.addView(bg, new FrameLayout.LayoutParams(-1, -1));

        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(buildHeader());
        stage = new FrameLayout(this);
        column.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        snack = Ui.text(this, "", 13.5f, Ui.TEXT);
        snack.setGravity(Gravity.CENTER);
        snack.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 14));
        snack.setAlpha(0f);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sp.topMargin = Ui.dp(this, 70);
        sp.leftMargin = sp.rightMargin = Ui.dp(this, 22);
        root.addView(snack, sp);
        setContentView(root);

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int top, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets ime = ins.getInsets(WindowInsets.Type.ime());
                top = bars.top; bottom = Math.max(bars.bottom, ime.bottom);
            } else {
                top = ins.getSystemWindowInsetTop(); bottom = ins.getSystemWindowInsetBottom();
            }
            column.setPadding(0, top, 0, bottom);
            return ins;
        });

        Session s = Session.I;
        if (s.scanning) show(new ScanScreen(this), true);
        else if (s.finished && !s.results.isEmpty()) show(new ResultsScreen(this), true);
        else show(new HomeScreen(this), true);
    }

    private View buildHeader() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(Ui.dp(this, 24), Ui.dp(this, 14), Ui.dp(this, 24), Ui.dp(this, 6));
        TextView name = Ui.text(this, "LIQUIDLENS", 22, Ui.TEXT);
        name.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        name.setLetterSpacing(0.32f);
        TextView sub = Ui.caption(this, "Visual search engine · on-device", Ui.CYAN);
        sub.setTextSize(9.5f);
        h.addView(name);
        h.addView(sub, Ui.lp(this, -2, -2, 0, 5, 0, 12));
        steps = new StepBar(this);
        h.addView(steps, new LinearLayout.LayoutParams(-1, -2));
        return h;
    }

    // ------------------------------------------------------------------ navigation

    void setStep(int s) { steps.setStep(s); bg.setCalm(s == 2); }

    void show(Screen next, boolean forward) {
        final Screen old = current;
        current = next;
        final View nv = next.view();
        nv.setAlpha(0f);
        stage.addView(nv, new FrameLayout.LayoutParams(-1, -1));
        final float shift = Ui.dp(this, 56) * (forward ? 1 : -1);
        nv.setTranslationX(shift);
        nv.setScaleX(0.97f); nv.setScaleY(0.97f);
        nv.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setDuration(520)
                .setInterpolator(new DecelerateInterpolator(2.2f)).start();
        if (old != null) {
            final View ov = old.view();
            old.onHide();
            ov.animate().alpha(0f).translationX(-shift * 0.6f).scaleX(0.97f).scaleY(0.97f).setDuration(320)
                    .setListener(new AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(Animator a) { stage.removeView(ov); ov.animate().setListener(null); }
                    }).start();
        }
        next.onShow();
    }

    /** Glass toast, used for validation messages. */
    void flash(String msg, boolean error) {
        snack.setText(msg);
        snack.setTextColor(error ? 0xFFFFD3DA : Ui.TEXT);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 18));
        g.setColor(error ? 0xEE3A0F1C : 0xEE0F1B3A);
        g.setStroke(Ui.dp(this, 1), error ? Ui.RED : Ui.CYAN);
        snack.setBackground(g);
        snack.animate().cancel();
        snack.setTranslationY(-Ui.dp(this, 20));
        snack.animate().alpha(1f).translationY(0).setDuration(380).setInterpolator(new OvershootInterpolator(1.6f))
                .withEndAction(() -> snack.animate().alpha(0f).setStartDelay(2600).setDuration(400).start()).start();
        if (error) Ui.shake(snack);
    }

    SharedPreferences prefs() { return prefs; }

    // ------------------------------------------------------------------ lifecycle / input

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        bg.feed(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_IMAGE && res == RESULT_OK && data != null && data.getData() != null && current != null)
            current.onImagePicked(data.getData());
    }

    @Override public void onBackPressed() {
        if (current != null && current.onBack()) return;
        super.onBackPressed();
    }

    @Override protected void onResume() {
        super.onResume();
        if (current != null) current.onShow();
    }

    @Override protected void onPause() {
        super.onPause();
        Session.I.apiKey = Session.I.apiKey == null ? "" : Session.I.apiKey;
        prefs.edit().putString("apiKey", Session.I.apiKey).apply();
    }
}
