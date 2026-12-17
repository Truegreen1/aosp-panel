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
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.lang.reflect.Method;

/**
 * Reusable Pixel-style Quick Settings pill tile.
 * Updates in place with animated corner-radius morphing, color crossfades,
 * cached icon bitmaps, ripple feedback, press scale, and secondary status labels.
 */
final class TileView extends LinearLayout {
    private static final ArgbEvaluator ARGB = new ArgbEvaluator();

    private final GradientDrawable bgDrawable;
    private final ImageView iconView;
    private final TextView labelView;
    private final TextView subView;

    private Object tile;
    private int currentState = -1;
    private int currentBgColor = Theme.SURFACE;
    private float currentRadiusPx;
    private int lastIconHash = 0;
    private ValueAnimator morphAnim;

    TileView(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Theme.dp(c, 16), Theme.dp(c, 10), Theme.dp(c, 14), Theme.dp(c, 10));
        setClickable(true);
        setFocusable(true);

        currentRadiusPx = Theme.dpf(c, Theme.RADIUS_TILE_OFF);
        bgDrawable = Theme.rounded(c, Theme.SURFACE, Theme.RADIUS_TILE_OFF);
        GradientDrawable mask = Theme.rounded(c, 0xFFFFFFFF, Theme.RADIUS_TILE_OFF);
        setBackground(new RippleDrawable(ColorStateList.valueOf(Theme.RIPPLE_LIGHT), bgDrawable, mask));

        iconView = new ImageView(c);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconSize = Theme.dp(c, 22);
        LayoutParams iconLp = new LayoutParams(iconSize, iconSize);
        iconLp.rightMargin = Theme.dp(c, 12);
        addView(iconView, iconLp);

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

        Theme.attachPressScale(this, 0.95f);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                invokeTile("click");
            }
        });
        setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                invokeTile("longClick");
                return true;
            }
        });
    }

    void bind(Object tileObj, Object stateObj, boolean animate) {
        this.tile = tileObj;
        int state = readInt(stateObj, "state", 1);
        CharSequence label = readCharSeq(stateObj, "label");
        CharSequence secondary = readCharSeq(stateObj, "secondaryLabel");

        labelView.setText(label != null ? label : "");
        if (secondary != null && secondary.toString().trim().length() > 0) {
            subView.setText(secondary);
            subView.setVisibility(View.VISIBLE);
        } else {
            subView.setVisibility(View.GONE);
        }

        int targetBg;
        int targetFg;
        int targetSub;
        float targetRadius;
        int targetRipple;

        if (state == 2) { // STATE_ACTIVE
            targetBg = Theme.ACCENT;
            targetFg = Theme.ON_ACCENT;
            targetSub = 0xCC062E6F;
            targetRadius = Theme.dpf(getContext(), Theme.RADIUS_TILE_ON);
            targetRipple = Theme.RIPPLE_DARK;
        } else if (state == 0) { // STATE_UNAVAILABLE
            targetBg = Theme.SURFACE_DIM;
            targetFg = Theme.ON_SURFACE_DIM;
            targetSub = Theme.ON_SURFACE_DIM;
            targetRadius = Theme.dpf(getContext(), Theme.RADIUS_TILE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
        } else { // STATE_INACTIVE
            targetBg = Theme.SURFACE;
            targetFg = Theme.ON_SURFACE;
            targetSub = Theme.ON_SURFACE_MUTED;
            targetRadius = Theme.dpf(getContext(), Theme.RADIUS_TILE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
        }

        labelView.setTextColor(targetFg);
        subView.setTextColor(targetSub);
        iconView.setColorFilter(targetFg, PorterDuff.Mode.SRC_IN);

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
            if (hash == lastIconHash && iconView.getDrawable() != null) {
                return;
            }
            Drawable d = (Drawable) XposedHelpers.callMethod(icon, "getDrawable", getContext());
            if (d == null) return;

            // Snapshot into our own Bitmap so Samsung's shared drawable is never mutated/tinted
            int size = Theme.dp(getContext(), 22);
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
