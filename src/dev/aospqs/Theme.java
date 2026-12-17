package dev.aospqs;

import android.content.Context;
import android.content.res.ColorStateList;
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
 * Material 3 Expressive (Android 16 QPR1) dark slate & soft mint-teal palette
 * with springy overshoot animations and ancestor touch-locking helpers.
 */
final class Theme {
    // Frosted dark slate scrim & tonal surfaces (inspired by A16 QPR1 Expressive)
    static final int SCRIM             = 0xE6111616;
    static final int SURFACE           = 0xFF232A2A;
    static final int SURFACE_ALT       = 0xFF2E3636;
    static final int SURFACE_DIM       = 0xFF1A2020;

    // Soft mint-teal Material 3 Expressive accent
    static final int ACCENT            = 0xFFAADAD3;
    static final int ACCENT_TRACK      = 0xFFAADAD3;
    static final int ON_ACCENT         = 0xFF0A2E2B;
    static final int ON_ACCENT_SOFT    = 0xFFD9F0EC;

    // Text & icon colors
    static final int ON_SURFACE        = 0xFFEAF0EF;
    static final int ON_SURFACE_MUTED  = 0xFF9EB0AE;
    static final int ON_SURFACE_DIM    = 0xFF667573;

    // Ripple tints
    static final int RIPPLE_LIGHT      = 0x2EFFFFFF;
    static final int RIPPLE_DARK       = 0x260A2E2B;

    // Shared typefaces
    static final Typeface FONT_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface FONT_MEDIUM  = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Expressive corner radii (dp)
    static final int RADIUS_WIDE_OFF   = 32;
    static final int RADIUS_WIDE_ON    = 20;
    static final int RADIUS_COMPACT_OFF = 30;
    static final int RADIUS_COMPACT_ON  = 18;
    static final int RADIUS_CARD       = 26;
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
                        .setDuration(80)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(240)
                        .setInterpolator(new OvershootInterpolator(1.5f))
                        .start();
                }
                return false;
            }
        });
    }

    /**
     * Staggered Expressive overshoot drop-in animation for panel sections and rows.
     */
    static void overshootIn(View v, long delayMs, long durationMs, float offsetDp) {
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(-dpf(v.getContext(), offsetDp));
        v.setScaleX(0.97f);
        v.setScaleY(0.97f);
        v.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(delayMs)
            .setDuration(durationMs)
            .setInterpolator(new OvershootInterpolator(1.28f))
            .start();
    }

    /**
     * Walks all ancestor ViewParents to stop Samsung's shade and ScrollView from
     * stealing active horizontal/vertical drag gestures.
     */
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
