package com.liquidlens.app;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.animation.CycleInterpolator;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Design tokens + small view factories for the liquid-glass look. */
final class Ui {
    private Ui() {}

    static final int BG = 0xFF05060F, CYAN = 0xFF22E5FF, VIOLET = 0xFF8B5CFF, MAGENTA = 0xFFFF4FD8,
            BLUE = 0xFF2D6BFF, LIME = 0xFF6BFFB0, AMBER = 0xFFFFB84D, RED = 0xFFFF5470,
            TEXT = 0xFFF2F5FF, TEXT2 = 0xB3F2F5FF, TEXT3 = 0x73F2F5FF;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    static int alpha(int color, float a) { return (color & 0x00FFFFFF) | (Math.round(255 * a) << 24); }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Small futuristic caps label. */
    static TextView caption(Context c, String s, int color) {
        TextView t = text(c, s.toUpperCase(), 11, color);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLetterSpacing(0.22f);
        return t;
    }

    static TextView heading(Context c, String s, float sp) {
        TextView t = text(c, s, sp, TEXT);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setLetterSpacing(0.02f);
        return t;
    }

    static TextView mono(Context c, String s, float sp, int color) {
        TextView t = text(c, s, sp, color);
        t.setTypeface(Typeface.MONOSPACE);
        return t;
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    static EditText input(Context c, String hint, String value, int inputType) {
        final EditText e = new EditText(c);
        e.setHint(hint); e.setText(value);
        e.setInputType(inputType);
        e.setTextColor(TEXT); e.setHintTextColor(TEXT3);
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setPadding(dp(c, 16), dp(c, 13), dp(c, 16), dp(c, 13));
        e.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(c, 16));
        bg.setColor(alpha(0xFFFFFFFF, 0.07f));
        bg.setStroke(dp(c, 1), alpha(0xFFFFFFFF, 0.16f));
        e.setBackground(bg);
        GradientDrawable cursor = new GradientDrawable();
        cursor.setColor(CYAN); cursor.setSize(dp(c, 2), dp(c, 20));
        e.setTextCursorDrawable(cursor);
        e.setOnFocusChangeListener((v, focus) -> bg.setStroke(dp(c, focus ? 2 : 1), focus ? CYAN : alpha(0xFFFFFFFF, 0.16f)));
        return e;
    }

    static final int T_TEXT = InputType.TYPE_CLASS_TEXT, T_DECIMAL = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED;

    static void shake(View v) {
        ObjectAnimator a = ObjectAnimator.ofFloat(v, View.TRANSLATION_X, 0, 14, 0);
        a.setInterpolator(new CycleInterpolator(3));
        a.setDuration(380);
        a.start();
    }

    static View spacer(Context c, float h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, h)));
        return v;
    }

    static int mix(int a, int b, float t) {
        return Color.argb((int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}
