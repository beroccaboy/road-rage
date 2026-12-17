package app.roadrage.android;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.TextView;

/** Small helpers for building the screens in code. */
final class Ui {
    static final int BG = 0xFF0E1A2B;
    static final int CARD = 0xFF16263D;
    static final int ACCENT = 0xFFFFC233;

    private Ui() {}

    /**
     * True when the phone's "Remove animations" setting is on (animation scale 0). Road Rage then
     * keeps the menu traffic still and the celebrations simple, but still shows every point (RR-012).
     */
    static boolean reducedMotion(Context c) {
        try {
            return android.provider.Settings.Global.getFloat(c.getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    static void hideSystemBars(Activity a) {
        a.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /**
     * The parts of the screen to keep text and buttons out of: the camera cutout and any system bars
     * that are showing. Android 15 draws apps edge to edge, so these must be handled by the app.
     * Cutout insets need API 28, which this project doesn't compile against, so they are read by reflection.
     * Returns {left, top, right, bottom} in pixels.
     */
    @SuppressWarnings("deprecation")
    static int[] safeInsets(WindowInsets in) {
        int[] r = {in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom()};
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try {
                Object cut = WindowInsets.class.getMethod("getDisplayCutout").invoke(in);
                if (cut != null) {
                    Class<?> k = cut.getClass();
                    r[0] = Math.max(r[0], (Integer) k.getMethod("getSafeInsetLeft").invoke(cut));
                    r[1] = Math.max(r[1], (Integer) k.getMethod("getSafeInsetTop").invoke(cut));
                    r[2] = Math.max(r[2], (Integer) k.getMethod("getSafeInsetRight").invoke(cut));
                    r[3] = Math.max(r[3], (Integer) k.getMethod("getSafeInsetBottom").invoke(cut));
                }
            } catch (Exception ignored) {
                // No cutout information: keep the system bar insets.
            }
        }
        return r;
    }

    /** Pads a screen's root view so nothing sits under the cutout or the bars, keeping its own padding too. */
    static void padForSafeArea(final View v) {
        final int l = v.getPaddingLeft(), t = v.getPaddingTop(), r = v.getPaddingRight(), b = v.getPaddingBottom();
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets in) {
                int[] s = safeInsets(in);
                view.setPadding(l + s[0], t + s[1], r + s[2], b + s[3]);
                return in;
            }
        });
        v.requestApplyInsets();
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static TextView text(Context c, String s, float sp, int colour, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    static Button button(Context c, String s, boolean primary) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextColor(primary ? 0xFF1B1B1B : 0xFFFFFFFF);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(c, 26));
        bg.setColor(primary ? ACCENT : 0xFF2A3B55);
        b.setBackground(bg);
        int pad = dp(c, 14);
        b.setPadding(pad * 2, pad, pad * 2, pad);
        return b;
    }

    static View swatch(Context c, int colour, int sizeDp) {
        View v = new View(c);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(colour);
        d.setStroke(dp(c, 2), 0xFFFFFFFF);
        v.setBackground(d);
        v.setMinimumWidth(dp(c, sizeDp));
        v.setMinimumHeight(dp(c, sizeDp));
        return v;
    }
}
