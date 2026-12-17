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
 * Translucent Material 3 Expressive glass palette designed to sit on top of
 * One UI 9's live blurred Quick Panel background.
 */
final class Theme {
    // Translucent tinted glass so Samsung's live blur shines right through
    static final int SCRIM             = 0x280A0F0F;
    static final int SURFACE           = 0xA81D2424;
    static final int SURFACE_ALT       = 0x992D3636;
    static final int SURFACE_DIM       = 0x7A161C1C;
    static final int GLASS_BORDER      = 0x1EFFFFFF;

    // Soft mint-teal Material 3 Expressive accent
    static final int ACCENT            = 0xF0AADAD3;
    static final int ACCENT_TRACK      = 0xF2AADAD3;
    static final int ON_ACCENT         = 0xFF0A2E2B;
    static final int ON_ACCENT_SOFT    = 0xFFD9F0EC;

    // Text & icon colors
    static final int ON_SURFACE        = 0xFFF2F6F5;
    static final int ON_SURFACE_MUTED  = 0xFFC0D0CE;
    static final int ON_SURFACE_DIM    = 0xFF839391;

    // Ripple tints
    static final int RIPPLE_LIGHT      = 0x33FFFFFF;
    static final int RIPPLE_DARK       = 0x260A2E2B;

    // Shared typefaces
    static final Typeface FONT_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface FONT_MEDIUM  = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Expressive corner radii (dp)
    static final int RADIUS_WIDE_OFF    = 32;
    static final int RADIUS_WIDE_ON     = 20;
    static final int RADIUS_COMPACT_OFF = 32;
    static final int RADIUS_COMPACT_ON  = 18;
    static final int RADIUS_CARD        = 26;
    static final int RADIUS_CHIP        = 18;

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
