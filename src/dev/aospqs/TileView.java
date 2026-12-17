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
import android.view.MotionEvent;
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
 * Pixel OS (Android 16 QPR1) Expressive Quick Settings tile.
 * In Edit Mode: keeps the real tile icon/label crisp and visible, adds a subtle
 * top-right remove (-) badge, a right-edge pill resize handle (drag or tap to
 * resize between 1x1 and 2x1), and supports long-press drag-and-drop reordering.
 */
final class TileView extends FrameLayout {
    interface EditCallbacks {
        void onRemove(String spec);
        void onToggleSize(String spec);
        void onDragStart(TileView view, String spec, float rawX, float rawY);
        void onDragMove(float rawX, float rawY);
        void onDragEnd();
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
    private final FrameLayout removeBadge;
    private final FrameLayout resizeHandle;

    private Object tile;
    private int currentState = -1;
    private int currentBgColor = Theme.SURFACE;
    private float currentRadiusPx;
    private int lastIconHash = 0;
    private ValueAnimator morphAnim;
    private boolean editing = false;
    private boolean dragging = false;

    TileView(Context c, final String spec, final boolean compact, final EditCallbacks editCb) {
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
            inner.setPadding(Theme.dp(c, 9), Theme.dp(c, 6), Theme.dp(c, 16), Theme.dp(c, 6));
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

        // Pixel OS Edit Mode: top-right remove badge
        removeBadge = new FrameLayout(c);
        removeBadge.setBackground(Theme.rippleRounded(c, 0xE63D4444, 11, Theme.RIPPLE_LIGHT));
        ImageView closeIv = new ImageView(c);
        closeIv.setImageDrawable(Icons.make(c, Icons.CLOSE, 0xFFFFFFFF, 11));
        removeBadge.addView(closeIv, new LayoutParams(Theme.dp(c, 11), Theme.dp(c, 11), Gravity.CENTER));
        removeBadge.setVisibility(View.GONE);
        removeBadge.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (editCb != null) editCb.onRemove(spec);
            }
        });
        LayoutParams rmLp = new LayoutParams(Theme.dp(c, 22), Theme.dp(c, 22), Gravity.TOP | Gravity.END);
        rmLp.topMargin = -Theme.dp(c, 3);
        rmLp.rightMargin = -Theme.dp(c, 3);
        addView(removeBadge, rmLp);

        // Pixel OS Edit Mode: right-edge vertical pill resize handle (tap OR drag horizontally to resize!)
        resizeHandle = new FrameLayout(c);
        View pill = new View(c);
        pill.setBackground(Theme.rounded(c, Theme.ACCENT, 3));
        resizeHandle.addView(pill, new LayoutParams(Theme.dp(c, 4.5f), Theme.dp(c, 22), Gravity.CENTER));
        resizeHandle.setVisibility(View.GONE);
        resizeHandle.setOnTouchListener(new OnTouchListener() {
            float downX;
            boolean triggered;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    downX = e.getRawX();
                    triggered = false;
                    Theme.lockAncestors(v, true);
                    return true;
                } else if (a == MotionEvent.ACTION_MOVE) {
                    float dx = e.getRawX() - downX;
                    float thresh = Theme.dpf(v.getContext(), 20);
                    if (!triggered && ((compact && dx > thresh) || (!compact && dx < -thresh))) {
                        triggered = true;
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (editCb != null) editCb.onToggleSize(spec);
                    }
                    return true;
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    Theme.lockAncestors(v, false);
                    if (!triggered && a == MotionEvent.ACTION_UP) {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        if (editCb != null) editCb.onToggleSize(spec);
                    }
                    return true;
                }
                return false;
            }
        });
        LayoutParams rhLp = new LayoutParams(Theme.dp(c, 20), -1, Gravity.END | Gravity.CENTER_VERTICAL);
        addView(resizeHandle, rhLp);

        // Unified touch handler for normal clicks + Edit Mode hold-to-drag reordering
        setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (editing && dragging) {
                    int a = e.getActionMasked();
                    if (a == MotionEvent.ACTION_MOVE) {
                        if (editCb != null) editCb.onDragMove(e.getRawX(), e.getRawY());
                        return true;
                    } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                        dragging = false;
                        setElevation(0f);
                        animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180)
                            .setInterpolator(new OvershootInterpolator(1.3f)).start();
                        Theme.lockAncestors(v, false);
                        if (editCb != null) editCb.onDragEnd();
                        return true;
                    }
                }
                return false;
            }
        });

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
                if (editing) {
                    // Start live hold-to-drag reorder (just like Pixel OS!)
                    dragging = true;
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    Theme.lockAncestors(v, true);
                    setElevation(Theme.dpf(getContext(), 10));
                    animate().scaleX(1.07f).scaleY(1.07f).alpha(0.92f).setDuration(120).start();
                    if (editCb != null) {
                        int[] loc = new int[2];
                        getLocationOnScreen(loc);
                        editCb.onDragStart(TileView.this, spec, loc[0] + getWidth() * 0.5f, loc[1] + getHeight() * 0.5f);
                    }
                    return true;
                }
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                invokeTile("longClick");
                return true;
            }
        });
    }

    String getSpec() {
        return spec;
    }

    boolean isCompact() {
        return compact;
    }

    void setEditing(boolean enable) {
        if (editing == enable) return;
        editing = enable;
        removeBadge.setVisibility(enable ? View.VISIBLE : View.GONE);
        resizeHandle.setVisibility(enable ? View.VISIBLE : View.GONE);
        if (enable) {
            bgDrawable.setStroke(Math.max(2, Theme.dp(getContext(), 1.3f)), Theme.ACCENT);
        } else {
            dragging = false;
            setElevation(0f);
            setScaleX(1f);
            setScaleY(1f);
            setAlpha(1f);
            bgDrawable.setStroke(Math.max(1, Theme.dp(getContext(), 0.8f)), Theme.GLASS_BORDER);
        }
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
            targetSub = (Theme.ON_ACCENT & 0x00FFFFFF) | 0xCC000000;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_ON : Theme.RADIUS_WIDE_ON);
            targetRipple = Theme.RIPPLE_DARK;
            badgeColor = 0x00000000;
            strokeColor = editing ? 0xFFFFFFFF : 0x38FFFFFF;
        } else if (state == 0) {
            targetBg = Theme.SURFACE_DIM;
            targetFg = Theme.ON_SURFACE_DIM;
            targetSub = Theme.ON_SURFACE_DIM;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
            badgeColor = compact ? 0x00000000 : 0x55222A2A;
            strokeColor = editing ? Theme.ACCENT : 0x12FFFFFF;
        } else {
            targetBg = Theme.SURFACE;
            targetFg = Theme.ON_SURFACE;
            targetSub = Theme.ON_SURFACE_MUTED;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
            badgeColor = compact ? 0x00000000 : Theme.SURFACE_ALT;
            strokeColor = editing ? Theme.ACCENT : Theme.GLASS_BORDER;
        }

        iconBadgeBg.setColor(badgeColor);
        bgDrawable.setStroke(Math.max(1, Theme.dp(getContext(), editing ? 1.3f : 0.8f)), strokeColor);
        iconView.setColorFilter(targetFg, PorterDuff.Mode.SRC_IN);

        if (!compact && labelView != null && subView != null) {
            labelView.setTextColor(targetFg);
            subView.setTextColor(targetSub);
        }

        if (getBackground() instanceof RippleDrawable) {
            ((RippleDrawable) getBackground()).setColor(ColorStateList.valueOf(targetRipple));
        }

        if (state != currentState || (currentBgColor != targetBg && morphAnim == null)) {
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
        morphAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                morphAnim = null;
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
