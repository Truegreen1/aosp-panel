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
 * Material 3 / Pixel dark tonal palette and shared view/animation helpers.
 * Uses only Android API 23+ framework classes for zero-dependency builds.
 */
final class Theme {
    // Surface & scrim colors (Pixel dark quick settings)
    static final int SCRIM             = 0xE60D0F12;
    static final int SURFACE           = 0xFF1F2227;
    static final int SURFACE_ALT       = 0xFF282C33;
    static final int SURFACE_DIM       = 0xFF17191D;

    // Accent colors (Material You Pixel blue)
    static final int ACCENT            = 0xFFA8C7FA;
    static final int ON_ACCENT         = 0xFF062E6F;
    static final int ACCENT_CONTAINER  = 0xFF284777;
    static final int ON_ACCENT_SOFT    = 0xFFD3E3FD;

    // Text & icon colors
    static final int ON_SURFACE        = 0xFFE3E2E6;
    static final int ON_SURFACE_MUTED  = 0xFF9EA3AE;
    static final int ON_SURFACE_DIM    = 0xFF6B707A;

    // Ripple tints
    static final int RIPPLE_LIGHT      = 0x33FFFFFF;
    static final int RIPPLE_DARK       = 0x26062E6F;

    // Shared typefaces
    static final Typeface FONT_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface FONT_MEDIUM  = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Corner radii (dp)
    static final int RADIUS_TILE_OFF   = 38;
    static final int RADIUS_TILE_ON    = 22;
    static final int RADIUS_CARD       = 28;
    static final int RADIUS_PILL       = 24;
    static final int RADIUS_CHIP       = 20;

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

    /**
     * Attaches a subtle Pixel-style press scale spring without overriding click/long-click.
     */
    static void attachPressScale(final View target, final float pressedScale) {
        target.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(90)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(220)
                        .setInterpolator(new OvershootInterpolator(1.3f))
                        .start();
                }
                return false;
            }
        });
    }

    static void fadeIn(View v, long duration) {
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(-dpf(v.getContext(), 8));
        v.setVisibility(View.VISIBLE);
        v.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(duration)
            .setInterpolator(new DecelerateInterpolator(1.6f))
            .setListener(null)
            .start();
    }

    static void fadeOut(final View v, long duration) {
        v.animate().cancel();
        v.animate()
            .alpha(0f)
            .setDuration(duration)
            .setInterpolator(new DecelerateInterpolator())
            .setListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    v.setVisibility(View.INVISIBLE);
                    v.setAlpha(1f);
                }
            })
            .start();
    }

    static int statusBarHeight(Context c) {
        int resId = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            return c.getResources().getDimensionPixelSize(resId);
        }
        return dp(c, 36);
    }
}
