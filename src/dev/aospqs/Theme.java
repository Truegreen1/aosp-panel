package dev.aospqs;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Dynamic Material You palette that reads the phone's active Android 12+ / One UI 9
 * color scheme (system_accent1_* and system_neutral1_*) at runtime, layered as
 * frosted translucent glass over Samsung's live Quick Panel blur.
 */
final class Theme {
    // Dynamic runtime colors (populated by refreshDynamicPalette, defaults to mint-teal)
    static int SCRIM             = 0x280A0F0F;
    static int SURFACE           = 0xB81C2323;
    static int SURFACE_ALT       = 0xAD303939;
    static int SURFACE_DIM       = 0x8C151B1B;
    static int GLASS_BORDER      = 0x20FFFFFF;

    static int ACCENT            = 0xF2AADAD3;
    static int ACCENT_TRACK      = 0xF5AADAD3;
    static int ON_ACCENT         = 0xFF0A2E2B;
    static int ON_ACCENT_SOFT    = 0xFFD9F0EC;

    static int ON_SURFACE        = 0xFFF2F6F5;
    static int ON_SURFACE_MUTED  = 0xFFC0D0CE;
    static int ON_SURFACE_DIM    = 0xFF839391;

    static final int RIPPLE_LIGHT = 0x33FFFFFF;
    static final int RIPPLE_DARK  = 0x26000000;

    static final Typeface FONT_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface FONT_MEDIUM  = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface FONT_BOLD    = Typeface.create("sans-serif", Typeface.BOLD);

    static final int RADIUS_WIDE_OFF    = 32;
    static final int RADIUS_WIDE_ON     = 20;
    static final int RADIUS_COMPACT_OFF = 32;
    static final int RADIUS_COMPACT_ON  = 16;
    static final int RADIUS_CARD        = 26;
    static final int RADIUS_CHIP        = 18;

    private Theme() {}

    /**
     * Reads active Material You / wallpaper monet colors from Android framework resources.
     * Safe on API 23 compilation because resource IDs are resolved at runtime.
     */
    static void refreshDynamicPalette(Context c) {
        int a200 = sysColor(c, "system_accent1_200", 0);
        int a100 = sysColor(c, "system_accent1_100", 0);
        int a800 = sysColor(c, "system_accent1_800", 0);
        int a900 = sysColor(c, "system_accent1_900", 0);
        int n900 = sysColor(c, "system_neutral1_900", 0);
        int n800 = sysColor(c, "system_neutral2_800", 0);
        int n100 = sysColor(c, "system_neutral1_100", 0);
        int n200 = sysColor(c, "system_neutral2_200", 0);

        if (a200 != 0) {
            ACCENT = withAlpha(a200, 0xF2);
            ACCENT_TRACK = withAlpha(a200, 0xF5);
        }
        if (a800 != 0 || a900 != 0) {
            ON_ACCENT = (a900 != 0 ? a900 : a800) | 0xFF000000;
        }
        if (a100 != 0) {
            ON_ACCENT_SOFT = a100 | 0xFF000000;
        }
        if (n900 != 0) {
            SURFACE = withAlpha(shiftLightness(n900, 1.20f), 0xB8);
            SURFACE_DIM = withAlpha(n900, 0x8C);
            SCRIM = withAlpha(n900, 0x2A);
        }
        if (n800 != 0) {
            SURFACE_ALT = withAlpha(n800, 0xAD);
        }
        if (n100 != 0) {
            ON_SURFACE = n100 | 0xFF000000;
        }
        if (n200 != 0) {
            ON_SURFACE_MUTED = withAlpha(n200, 0xD9);
            ON_SURFACE_DIM = withAlpha(n200, 0x80);
        }
    }

    private static int sysColor(Context c, String name, int fallback) {
        try {
            Resources res = c.getResources();
            int id = res.getIdentifier(name, "color", "android");
            if (id > 0) {
                return res.getColor(id);
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private static int shiftLightness(int color, float factor) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] = Math.max(0.08f, Math.min(0.28f, hsv[2] * factor));
        return Color.HSVToColor(hsv);
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static float dpf(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    static GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dpf(c, radiusDp));
        return g;
    }

    static GradientDrawable glassRounded(Context c, int color, float radiusDp, int strokeColor) {
        GradientDrawable g = rounded(c, color, radiusDp);
        if (strokeColor != 0) {
            g.setStroke(Math.max(1, dp(c, 0.8f)), strokeColor);
        }
        return g;
    }

    static Drawable rippleRounded(Context c, int color, float radiusDp, int rippleColor) {
        GradientDrawable content = rounded(c, color, radiusDp);
        GradientDrawable mask = rounded(c, 0xFFFFFFFF, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    static Drawable rippleGlass(Context c, int color, float radiusDp, int strokeColor, int rippleColor) {
        GradientDrawable content = glassRounded(c, color, radiusDp, strokeColor);
        GradientDrawable mask = rounded(c, 0xFFFFFFFF, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    static void attachPressScale(final View target, final float pressedScale) {
        target.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(75)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(240)
                        .setInterpolator(new OvershootInterpolator(1.55f))
                        .start();
                }
                return false;
            }
        });
    }

    static void overshootIn(View v, long delayMs, long durationMs, float offsetDp) {
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(-dpf(v.getContext(), offsetDp));
        v.setScaleX(0.96f);
        v.setScaleY(0.96f);
        v.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(delayMs)
            .setDuration(durationMs)
            .setInterpolator(new OvershootInterpolator(1.3f))
            .start();
    }

    static void lockAncestors(View v, boolean disallow) {
        ViewParent p = v.getParent();
        while (p != null) {
            p.requestDisallowInterceptTouchEvent(disallow);
            p = p.getParent();
        }
    }

    static int statusBarHeight(Context c) {
        int resId = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            return c.getResources().getDimensionPixelSize(resId);
        }
        return dp(c, 34);
    }
}
