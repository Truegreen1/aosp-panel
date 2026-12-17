package dev.aospqs;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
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
 * Dual-mode frosted Material 3 Expressive tile with dedicated Edit Mode
 * Move Left, Move Right, Resize (Wide <-> Compact), and Remove buttons.
 */
final class TileView extends FrameLayout {
    interface EditCallbacks {
        void onRemove(String spec);
        void onMove(String spec, int delta);
        void onToggleSize(String spec);
    }

    private static final ArgbEvaluator ARGB = new ArgbEvaluator();

    private final String spec;
    private final boolean compact;
    private final GradientDrawable bgDrawable;
    private final LinearLayout inner;
    private final FrameLayout iconWrap;
    private final GradientDrawable iconBadgeBg;
    private final ImageView iconView;
    private final TextView labelView;
    private final TextView subView;
    private final LinearLayout editOverlay;

    private Object tile;
    private int currentState = -1;
    private int currentBgColor = Theme.SURFACE;
    private float currentRadiusPx;
    private int lastIconHash = 0;
    private ValueAnimator morphAnim;
    private ObjectAnimator wiggleAnim;
    private boolean editing = false;

    TileView(Context c, final String spec, boolean compact, final EditCallbacks editCb) {
        super(c);
        this.spec = spec;
        this.compact = compact;
        setClickable(true);
        setFocusable(true);
        setClipChildren(false);
        setClipToPadding(false);

        float offR = compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF;
        currentRadiusPx = Theme.dpf(c, offR);
        bgDrawable = Theme.glassRounded(c, Theme.SURFACE, offR, Theme.GLASS_BORDER);
        GradientDrawable mask = Theme.rounded(c, 0xFFFFFFFF, offR);
        setBackground(new RippleDrawable(ColorStateList.valueOf(Theme.RIPPLE_LIGHT), bgDrawable, mask));

        inner = new LinearLayout(c);
        inner.setOrientation(LinearLayout.HORIZONTAL);
        inner.setGravity(compact ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        if (compact) {
            inner.setPadding(0, 0, 0, 0);
        } else {
            inner.setPadding(Theme.dp(c, 9), Theme.dp(c, 6), Theme.dp(c, 12), Theme.dp(c, 6));
        }

        iconWrap = new FrameLayout(c);
        iconBadgeBg = Theme.rounded(c, 0x00000000, 14);
        iconWrap.setBackground(iconBadgeBg);

        iconView = new ImageView(c);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconSize = Theme.dp(c, compact ? 23 : 20);
        iconWrap.addView(iconView, new LayoutParams(iconSize, iconSize, Gravity.CENTER));

        if (compact) {
            inner.addView(iconWrap, new LinearLayout.LayoutParams(Theme.dp(c, 42), Theme.dp(c, 42)));
            labelView = null;
            subView = null;
        } else {
            int badgeSize = Theme.dp(c, 44);
            LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(badgeSize, badgeSize);
            wrapLp.rightMargin = Theme.dp(c, 10);
            inner.addView(iconWrap, wrapLp);

            LinearLayout textCol = new LinearLayout(c);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setGravity(Gravity.CENTER_VERTICAL);

            labelView = new TextView(c);
            labelView.setTypeface(Theme.FONT_MEDIUM);
            labelView.setTextSize(13.5f);
            labelView.setSingleLine(true);
            labelView.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(labelView, new LinearLayout.LayoutParams(-1, -2));

            subView = new TextView(c);
            subView.setTypeface(Theme.FONT_REGULAR);
            subView.setTextSize(11.5f);
            subView.setSingleLine(true);
            subView.setEllipsize(TextUtils.TruncateAt.END);
            subView.setVisibility(View.GONE);
            textCol.addView(subView, new LinearLayout.LayoutParams(-1, -2));

            inner.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));
        }

        addView(inner, new LayoutParams(-1, -1));

        // Edit mode controls with an explicit Resize (↔) button
        editOverlay = new LinearLayout(c);
        editOverlay.setGravity(Gravity.CENTER);
        editOverlay.setVisibility(View.GONE);

        View leftBtn = miniChip(c, Icons.LEFT, 0xCC111616, compact ? 21 : 26, new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (editCb != null) editCb.onMove(spec, -1);
            }
        });
        View rightBtn = miniChip(c, Icons.RIGHT, 0xCC111616, compact ? 21 : 26, new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (editCb != null) editCb.onMove(spec, 1);
            }
        });
        View resizeBtn = miniChip(c, Icons.RESIZE, 0xDD285954, compact ? 21 : 26, new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (editCb != null) editCb.onToggleSize(spec);
            }
        });
        View removeBtn = miniChip(c, Icons.CLOSE, 0xCC9A2E2E, compact ? 21 : 26, new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (editCb != null) editCb.onRemove(spec);
            }
        });

        int gap = Theme.dp(c, 2);
        if (compact) {
            // 2-row micro grid so all 4 buttons fit cleanly with zero overlap
            editOverlay.setOrientation(LinearLayout.VERTICAL);
            LinearLayout topR = new LinearLayout(c);
            topR.setGravity(Gravity.CENTER);
            LinearLayout botR = new LinearLayout(c);
            botR.setGravity(Gravity.CENTER);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Theme.dp(c, 22), Theme.dp(c, 22));
            clp.setMargins(gap, gap, gap, gap);
            topR.addView(leftBtn, new LinearLayout.LayoutParams(clp));
            topR.addView(rightBtn, new LinearLayout.LayoutParams(clp));
            botR.addView(resizeBtn, new LinearLayout.LayoutParams(clp));
            botR.addView(removeBtn, new LinearLayout.LayoutParams(clp));

            editOverlay.addView(topR, new LinearLayout.LayoutParams(-2, -2));
            editOverlay.addView(botR, new LinearLayout.LayoutParams(-2, -2));
        } else {
            editOverlay.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Theme.dp(c, 28), Theme.dp(c, 28));
            clp.setMargins(gap * 2, 0, gap * 2, 0);
            editOverlay.addView(leftBtn, new LinearLayout.LayoutParams(clp));
            editOverlay.addView(rightBtn, new LinearLayout.LayoutParams(clp));
            editOverlay.addView(resizeBtn, new LinearLayout.LayoutParams(clp));
            editOverlay.addView(removeBtn, new LinearLayout.LayoutParams(clp));
        }

        addView(editOverlay, new LayoutParams(-1, -1, Gravity.CENTER));

        Theme.attachPressScale(this, compact ? 0.90f : 0.955f);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (editing) {
                    if (editCb != null) editCb.onToggleSize(spec);
                } else {
                    popBounce();
                    invokeTile("click");
                }
            }
        });
        setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (editing) return false;
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                invokeTile("longClick");
                return true;
            }
        });
    }

    boolean isCompact() {
        return compact;
    }

    void setEditing(boolean enable) {
        if (editing == enable) return;
        editing = enable;
        editOverlay.setVisibility(enable ? View.VISIBLE : View.GONE);
        inner.setAlpha(enable ? 0.25f : 1f);
        if (enable) startWiggle();
        else stopWiggle();
    }

    private void startWiggle() {
        stopWiggle();
        float dir = (spec.hashCode() & 1) == 0 ? 1f : -1f;
        wiggleAnim = ObjectAnimator.ofFloat(this, "rotation", -1.2f * dir, 1.2f * dir);
        wiggleAnim.setDuration(155);
        wiggleAnim.setRepeatMode(ValueAnimator.REVERSE);
        wiggleAnim.setRepeatCount(ValueAnimator.INFINITE);
        wiggleAnim.start();
    }

    private void stopWiggle() {
        if (wiggleAnim != null) {
            wiggleAnim.cancel();
            wiggleAnim = null;
        }
        setRotation(0f);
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
        int strokeColor;

        if (state == 2) {
            targetBg = Theme.ACCENT;
            targetFg = Theme.ON_ACCENT;
            targetSub = 0xCC0A2E2B;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_ON : Theme.RADIUS_WIDE_ON);
            targetRipple = Theme.RIPPLE_DARK;
            badgeColor = 0x00000000;
            strokeColor = 0x38FFFFFF;
        } else if (state == 0) {
            targetBg = Theme.SURFACE_DIM;
            targetFg = Theme.ON_SURFACE_DIM;
            targetSub = Theme.ON_SURFACE_DIM;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
            badgeColor = compact ? 0x00000000 : 0x55222A2A;
            strokeColor = 0x12FFFFFF;
        } else {
            targetBg = Theme.SURFACE;
            targetFg = Theme.ON_SURFACE;
            targetSub = Theme.ON_SURFACE_MUTED;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
            badgeColor = compact ? 0x00000000 : Theme.SURFACE_ALT;
            strokeColor = Theme.GLASS_BORDER;
        }

        iconBadgeBg.setColor(badgeColor);
        bgDrawable.setStroke(Math.max(1, Theme.dp(getContext(), 0.8f)), strokeColor);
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
        setScaleX(0.91f);
        setScaleY(0.91f);
        animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260)
            .setInterpolator(new OvershootInterpolator(1.9f))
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

            int size = Theme.dp(getContext(), compact ? 23 : 20);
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

    private static FrameLayout miniChip(Context c, int iconKind, int bgColor, int sizeDp, OnClickListener click) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Theme.rippleRounded(c, bgColor, sizeDp * 0.5f, Theme.RIPPLE_LIGHT));
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(Icons.make(c, iconKind, 0xFFFFFFFF, Math.max(10, sizeDp - 10)));
        f.addView(iv, new LayoutParams(Theme.dp(c, sizeDp - 10), Theme.dp(c, sizeDp - 10), Gravity.CENTER));
        f.setOnClickListener(click);
        return f;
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
