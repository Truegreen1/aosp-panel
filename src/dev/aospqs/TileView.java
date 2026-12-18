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
 * Android 16 QPR1 / Pixel OS Quick Settings tile.
 * In Edit Mode:
 * - Tap a tile to SELECT it -> shows accent border + right-edge pill resize handle.
 * - PULL the right-edge pill handle right to expand (1x1 -> 2x1) or left to shorten (2x1 -> 1x1)
 *   with live width stretch preview and spring-back (never toggles on accidental tap).
 * - Top header "Remove" button deletes the selected tile cleanly.
 * - Hold & drag any tile to reorder it live across the grid.
 */
final class TileView extends FrameLayout {
    interface EditCallbacks {
        void onSelect(String spec);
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
    private final FrameLayout resizeHandle;
    private final View resizePill;

    private Object tile;
    private int currentState = -1;
    private int currentBgColor = Theme.SURFACE;
    private float currentRadiusPx;
    private int lastIconHash = 0;
    private ValueAnimator morphAnim;
    private boolean editing = false;
    private boolean selected = false;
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

        // Real pull-to-expand / pull-to-shorten resize handle (ONLY shown when selected in Edit Mode).
        // Never calls bringToFront() because that reorders LinearLayout children to the right edge!
        resizeHandle = new FrameLayout(c);
        resizePill = new View(c);
        GradientDrawable pillBg = Theme.glassRounded(c, Theme.ACCENT, 4, 0xCC0E1414);
        pillBg.setStroke(Math.max(1, Theme.dp(c, 1f)), 0xCC0E1414);
        resizePill.setBackground(pillBg);
        resizeHandle.addView(resizePill, new LayoutParams(Theme.dp(c, 7), Theme.dp(c, 24), Gravity.CENTER));
        resizeHandle.setVisibility(View.GONE);
        resizeHandle.setOnTouchListener(new OnTouchListener() {
            float downX;
            int startW;
            int cellW;
            float origWeight;
            boolean crossedThreshold;
            ValueAnimator springAnim;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (!(TileView.this.getLayoutParams() instanceof LinearLayout.LayoutParams)) {
                    return false;
                }
                final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) TileView.this.getLayoutParams();
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    if (springAnim != null) { springAnim.cancel(); springAnim = null; }
                    downX = e.getRawX();
                    startW = Math.max(1, TileView.this.getWidth());
                    cellW = compact ? startW : Math.max(1, startW / 2);
                    origWeight = lp.weight > 0f ? lp.weight : (compact ? 1f : 2f);
                    crossedThreshold = false;
                    Theme.lockAncestors(v, true);
                    // Elevate without reordering child index inside LinearLayout
                    TileView.this.setElevation(Theme.dpf(v.getContext(), 10));
                    resizePill.animate().scaleX(1.3f).scaleY(1.18f).setDuration(90).start();
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    return true;
                } else if (a == MotionEvent.ACTION_MOVE) {
                    float dx = e.getRawX() - downX;
                    int minW = Math.round(cellW * 0.88f);
                    int maxW = Math.round(cellW * 2.08f);
                    int newW = Math.max(minW, Math.min(maxW, Math.round(startW + dx)));
                    // Resize LayoutParams.width directly so corners, icon & label stay razor-sharp
                    lp.weight = 0f;
                    lp.width = newW;
                    TileView.this.setLayoutParams(lp);
                    boolean nowCrossed = compact
                        ? (newW >= Math.round(cellW * 1.42f))
                        : (newW <= Math.round(cellW * 1.50f));
                    if (nowCrossed && !crossedThreshold) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    crossedThreshold = nowCrossed;
                    return true;
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    Theme.lockAncestors(v, false);
                    resizePill.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    TileView.this.setElevation(0f);
                    boolean commit = (a == MotionEvent.ACTION_UP) && crossedThreshold;
                    if (commit && editCb != null) {
                        lp.width = 0;
                        lp.weight = origWeight;
                        TileView.this.setLayoutParams(lp);
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        editCb.onToggleSize(spec);
                    } else {
                        final int curW = lp.width > 0 ? lp.width : startW;
                        springAnim = ValueAnimator.ofInt(curW, startW);
                        springAnim.setDuration(190);
                        springAnim.setInterpolator(new OvershootInterpolator(1.3f));
                        springAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                            @Override
                            public void onAnimationUpdate(ValueAnimator anim) {
                                lp.width = (Integer) anim.getAnimatedValue();
                                TileView.this.setLayoutParams(lp);
                            }
                        });
                        springAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(android.animation.Animator anim) {
                                lp.width = 0;
                                lp.weight = origWeight;
                                TileView.this.setLayoutParams(lp);
                                springAnim = null;
                            }
                        });
                        springAnim.start();
                    }
                    return true;
                }
                return false;
            }
        });
        LayoutParams rhLp = new LayoutParams(Theme.dp(c, 30), -1, Gravity.END | Gravity.CENTER_VERTICAL);
        rhLp.rightMargin = -Theme.dp(c, 10);
        addView(resizeHandle, rhLp);

        // Hold-to-drag touch forwarding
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
                    if (editCb != null) editCb.onSelect(spec);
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
                    dragging = true;
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    Theme.lockAncestors(v, true);
                    setPivotX(getWidth() * 0.5f);
                    setPivotY(getHeight() * 0.5f);
                    setElevation(Theme.dpf(getContext(), 10));
                    animate().scaleX(1.06f).scaleY(1.06f).alpha(0.92f).setDuration(110).start();
                    if (editCb != null) {
                        editCb.onSelect(spec);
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

    String getSpec() { return spec; }
    boolean isCompact() { return compact; }

    void setEditState(boolean enable, boolean isSelected) {
        this.editing = enable;
        this.selected = enable && isSelected;
        resizeHandle.setVisibility(this.selected ? View.VISIBLE : View.GONE);
        GradientDrawable pb = Theme.glassRounded(getContext(), Theme.ACCENT, 4, 0xCC0E1414); pb.setStroke(Math.max(1, Theme.dp(getContext(), 1f)), 0xCC0E1414); resizePill.setBackground(pb);
        if (!enable) {
            dragging = false;
            setElevation(0f);
            setScaleX(1f);
            setScaleY(1f);
            setAlpha(1f);
        }
        applyBorder();
    }

    private void applyBorder() {
        if (selected) {
            bgDrawable.setStroke(Math.max(2, Theme.dp(getContext(), 2.5f)), Theme.ACCENT);
        } else {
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

        if (state == 2) {
            targetBg = Theme.ACCENT;
            targetFg = Theme.ON_ACCENT;
            targetSub = (Theme.ON_ACCENT & 0x00FFFFFF) | 0xCC000000;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_ON : Theme.RADIUS_WIDE_ON);
            targetRipple = Theme.RIPPLE_DARK;
            badgeColor = 0x00000000;
        } else if (state == 0) {
            targetBg = Theme.SURFACE_DIM;
            targetFg = Theme.ON_SURFACE_DIM;
            targetSub = Theme.ON_SURFACE_DIM;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
            badgeColor = compact ? 0x00000000 : 0x55222A2A;
        } else {
            targetBg = Theme.SURFACE;
            targetFg = Theme.ON_SURFACE;
            targetSub = Theme.ON_SURFACE_MUTED;
            targetRadius = Theme.dpf(getContext(), compact ? Theme.RADIUS_COMPACT_OFF : Theme.RADIUS_WIDE_OFF);
            targetRipple = Theme.RIPPLE_LIGHT;
            badgeColor = compact ? 0x00000000 : Theme.SURFACE_ALT;
        }

        iconBadgeBg.setColor(badgeColor);
        applyBorder();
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

        updateIcon(stateObj, targetFg);
    }

    private void popBounce() {
        animate().cancel();
        setPivotX(getWidth() * 0.5f);
        setPivotY(getHeight() * 0.5f);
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

    private void updateIcon(Object stateObj, int fgColor) {
        try {
            Object supplier = safeField(stateObj, "iconSupplier");
            Object icon = supplier == null ? null : XposedHelpers.callMethod(supplier, "get");
            if (icon == null) icon = safeField(stateObj, "icon");
            if (icon != null) {
                int hash = System.identityHashCode(icon) ^ icon.hashCode();
                if (hash == lastIconHash && iconView.getDrawable() != null) return;

                Drawable d = (Drawable) XposedHelpers.callMethod(icon, "getDrawable", getContext());
                if (d != null) {
                    int size = Theme.dp(getContext(), compact ? 23 : 20);
                    Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    Rect oldBounds = d.copyBounds();
                    d.setBounds(0, 0, size, size);
                    d.draw(new Canvas(bmp));
                    d.setBounds(oldBounds);
                    iconView.setImageBitmap(bmp);
                    lastIconHash = hash;
                    return;
                }
            }
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS icon error: " + t);
        }
        // Fallback crisp vector icon so no tile is ever blank
        if (iconView.getDrawable() == null) {
            iconView.setImageDrawable(Icons.makeForSpec(getContext(), spec, fgColor, compact ? 23 : 20));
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
