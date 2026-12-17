package dev.aospqs;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Pixel OS / Material 3 dark OLED palette and animation helpers.
 * Uses only Android API 23+ framework classes for zero-dependency builds.
 */
final class Theme {
    // Deep OLED Pixel quick settings scrim & tonal surfaces
    static final int SCRIM             = 0xF507090C;
    static final int SURFACE           = 0xFF1F232B;
    static final int SURFACE_ALT       = 0xFF282D37;
    static final int SURFACE_DIM       = 0xFF14171C;

    // Accent colors (Material You Pixel blue)
    static final int ACCENT            = 0xFFA8C7FA;
    static final int ON_ACCENT         = 0xFF062E6F;
    static final int ON_ACCENT_SOFT    = 0xFFD8E6FF;

    // Text & icon colors
    static final int ON_SURFACE        = 0xFFECEEF2;
    static final int ON_SURFACE_MUTED  = 0xFFA2A8B4;
    static final int ON_SURFACE_DIM    = 0xFF666C78;

    // Ripple tints
    static final int RIPPLE_LIGHT      = 0x2EFFFFFF;
    static final int RIPPLE_DARK       = 0x24062E6F;

    // Shared typefaces
    static final Typeface FONT_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface FONT_MEDIUM  = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Corner radii (dp) — tuned to Pixel OS 15/16 proportions
    static final int RADIUS_TILE_OFF   = 32;
    static final int RADIUS_TILE_ON    = 20;
    static final int RADIUS_CARD       = 26;
    static final int RADIUS_PILL       = 26;
    static final int RADIUS_CHIP       = 18;

    private Theme() {}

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

    static Drawable rippleRounded(Context c, int color, float radiusDp, int rippleColor) {
        GradientDrawable content = rounded(c, color, radiusDp);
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
                        .setDuration(85)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(210)
                        .setInterpolator(new OvershootInterpolator(1.2f))
                        .start();
                }
                return false;
            }
        });
    }

    static void fadeIn(View v, long duration) {
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(-dpf(v.getContext(), 6));
        v.setVisibility(View.VISIBLE);
        v.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(duration)
            .setInterpolator(new DecelerateInterpolator(1.6f))
            .setListener(null)
            .start();
    }

    static int statusBarHeight(Context c) {
        int resId = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            return c.getResources().getDimensionPixelSize(resId);
        }
        return dp(c, 34);
    }
}
