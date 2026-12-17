package dev.aospqs;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.lang.reflect.Method;

/**
 * Dual-mode Material 3 Expressive Quick Settings tile:
 * - Wide mode: full pill tile with rounded icon badge on inactive state (A16 QPR1 split look)
 * - Compact mode: 1x1 circle (inactive) morphing into a rounded squircle (active)
 */
final class TileView extends LinearLayout {
    private static final ArgbEvaluator ARGB = new ArgbEvaluator();

    private final boolean compact;
    private final GradientDrawable bgDrawable;
    private final FrameLayout iconWrap;
    private final GradientDrawable iconBadgeBg;
    private final ImageView iconView;
    private final TextView labelView;
    private final TextView subView;

    private Object tile;
    private int currentState = -1;
    private int currentBgColor = Theme.SURFACE;
    private float currentRadiusPx;
    private int lastIconHash = 0;
    private ValueAnimator morphAnim;

    TileView(Context c, boolean compact) {
        super(c);
        this.compact = compact;
        setOrientation(HORIZONTAL);
        setGravity(compact ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        if (compact) {
            setPadding(0, 0, 0, 0);
        } else {
            setPadding(Theme.dp(c, 8), Theme.dp(c, 6), Theme.dp(c, 12), Theme.dp(c, 6));
        }
        setClickable(true);
        setFocusable(true);

        float offR = compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF;
        currentRadiusPx = Theme.dpf(c, offR);
        bgDrawable = Theme.rounded(c, Theme.SURFACE, offR);
        GradientDrawable mask = Theme.rounded(c, 0xFFFFFFFF, offR);
        setBackground(new RippleDrawable(ColorStateList.valueOf(Theme.RIPPLE_LIGHT), bgDrawable, mask));

        iconWrap = new FrameLayout(c);
        iconBadgeBg = Theme.rounded(c, 0x00000000, 14);
        iconWrap.setBackground(iconBadgeBg);

        iconView = new ImageView(c);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconSize = Theme.dp(c, compact ? 22 : 20);
        iconWrap.addView(iconView, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));

        if (compact) {
            addView(iconWrap, new LayoutParams(Theme.dp(c, 42), Theme.dp(c, 42)));
            labelView = null;
            subView = null;
        } else {
            int badgeSize = Theme.dp(c, 44);
            LayoutParams wrapLp = new LayoutParams(badgeSize, badgeSize);
            wrapLp.rightMargin = Theme.dp(c, 10);
            addView(iconWrap, wrapLp);

            LinearLayout textCol = new LinearLayout(c);
            textCol.setOrientation(VERTICAL);
            textCol.setGravity(Gravity.CENTER_VERTICAL);

            labelView = new TextView(c);
            labelView.setTypeface(Theme.FONT_MEDIUM);
            labelView.setTextSize(13.5f);
            labelView.setSingleLine(true);
            labelView.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(labelView, new LayoutParams(-1, -2));

            subView = new TextView(c);
            subView.setTypeface(Theme.FONT_REGULAR);
            subView.setTextSize(11.5f);
            subView.setSingleLine(true);
            subView.setEllipsize(TextUtils.TruncateAt.END);
            subView.setVisibility(View.GONE);
            textCol.addView(subView, new LayoutParams(-1, -2));

            addView(textCol, new LayoutParams(0, -2, 1f));
        }

        Theme.attachPressScale(this, compact ? 0.90f : 0.955f);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                popBounce();
                invokeTile("click");
            }
        });
        setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                invokeTile("longClick");
                return true;
            }
        });
    }

    boolean isCompact() {
        return compact;
    }

    void bind(Object tileObj, Object stateObj, boolean animate) {
        this.tile = tileObj;
        int state = readInt(stateObj, "state", 1);

        if (!compact && labelView != null && subView != null) {
            CharSequence label = readCharSeq(stateObj, "label");
            CharSequence secondary = readCharSeq(stateObj, "secondaryLabel");
            labelView.setText(label != null ? label : "");
            if (secondary != null && secondary.toString().trim().length() > 0) {
                subView.setText(secondary);
                subView.setVisibility(View.VISIBLE);
            } else {
                subView.setVisibility(View.GONE);
            }
        }

        int targetBg;
        int targetFg;
        int targetSub;
        float targetRadius;
        int targetRipple;
        int badgeColor;

        if (state == 2) {
            targetBg = Theme.ACCENT;
            targetFg = Theme.ON_ACCENT;
            targetSub = 0xCC0A2E2B;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_ON : Theme.RADIUS_WIDE_ON);
            targetRipple = Theme.RIPPLE_DARK;
            badgeColor = 0x00000000;
        } else if (state == 0) {
            targetBg = Theme.SURFACE_DIM;
            targetFg = Theme.ON_SURFACE_DIM;
            targetSub = Theme.ON_SURFACE_DIM;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
            badgeColor = compact ? 0x00000000 : 0xFF222929;
        } else {
            targetBg = Theme.SURFACE;
            targetFg = Theme.ON_SURFACE;
            targetSub = Theme.ON_SURFACE_MUTED;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
            badgeColor = compact ? 0x00000000 : Theme.SURFACE_ALT;
        }

        iconBadgeBg.setColor(badgeColor);
        iconView.setColorFilter(targetFg, PorterDuff.Mode.SRC_IN);

        if (!compact && labelView != null && subView != null) {
            labelView.setTextColor(targetFg);
            subView.setTextColor(targetSub);
        }

        if (getBackground() instanceof RippleDrawable) {
            ((RippleDrawable) getBackground()).setColor(ColorStateList.valueOf(targetRipple));
        }

        if (state != currentState) {
            if (animate && currentState != -1) {
                animateBg(currentBgColor, targetBg, currentRadiusPx, targetRadius);
            } else {
                if (morphAnim != null) morphAnim.cancel();
                currentBgColor = targetBg;
                currentRadiusPx = targetRadius;
                bgDrawable.setColor(targetBg);
                bgDrawable.setCornerRadius(targetRadius);
            }
            currentState = state;
        }

        updateIcon(stateObj);
    }

    private void popBounce() {
        animate().cancel();
        setScaleX(0.93f);
        setScaleY(0.93f);
        animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260)
            .setInterpolator(new OvershootInterpolator(1.8f))
            .start();
    }

    private void animateBg(final int fromColor, final int toColor, final float fromR, final float toR) {
        if (morphAnim != null) morphAnim.cancel();
        morphAnim = ValueAnimator.ofFloat(0f, 1f);
        morphAnim.setDuration(220);
        morphAnim.setInterpolator(new DecelerateInterpolator(1.5f));
        morphAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float f = (Float) animation.getAnimatedValue();
                int c = (Integer) ARGB.evaluate(f, fromColor, toColor);
                float r = fromR + (toR - fromR) * f;
                currentBgColor = c;
                currentRadiusPx = r;
                bgDrawable.setColor(c);
                bgDrawable.setCornerRadius(r);
            }
        });
        morphAnim.start();
    }

    private void updateIcon(Object stateObj) {
        try {
            Object supplier = safeField(stateObj, "iconSupplier");
            Object icon = supplier == null ? null : XposedHelpers.callMethod(supplier, "get");
            if (icon == null) icon = safeField(stateObj, "icon");
            if (icon == null) return;

            int hash = System.identityHashCode(icon) ^ icon.hashCode();
            if (hash == lastIconHash && iconView.getDrawable() != null) return;

            Drawable d = (Drawable) XposedHelpers.callMethod(icon, "getDrawable", getContext());
            if (d == null) return;

            int size = Theme.dp(getContext(), compact ? 22 : 20);
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Rect oldBounds = d.copyBounds();
            d.setBounds(0, 0, size, size);
            d.draw(new Canvas(bmp));
            d.setBounds(oldBounds);
            iconView.setImageBitmap(bmp);
            lastIconHash = hash;
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS icon error: " + t);
        }
    }

    private void invokeTile(String methodName) {
        if (tile == null) return;
        try {
            for (Method m : tile.getClass().getMethods()) {
                if (m.getName().equals(methodName) && m.getParameterTypes().length == 1) {
                    m.invoke(tile, new Object[] { null });
                    return;
                }
            }
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS tile " + methodName + " error: " + t);
        }
    }

    private static Object safeField(Object obj, String name) {
        if (obj == null) return null;
        try {
            return XposedHelpers.getObjectField(obj, name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readInt(Object obj, String name, int fallback) {
        Object v = safeField(obj, name);
        return v instanceof Integer ? (Integer) v : fallback;
    }

    private static CharSequence readCharSeq(Object obj, String name) {
        Object v = safeField(obj, name);
        return v instanceof CharSequence ? (CharSequence) v : null;
    }
}
