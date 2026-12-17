package dev.aospqs;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Full Pixel OS / AOSP Material 3 Quick Settings overlay panel.
 * Includes a touch-claiming QsScrollView so Samsung's shade doesn't steal vertical scrolls.
 */
final class PanelView extends LinearLayout {
    interface ModeListener {
        void onModeChanged(boolean samsungStock);
    }

    private static final List<String> PRIORITY_SPECS = Arrays.asList(
        "wifi", "internet", "bt", "bluetooth", "cell", "mobiledata",
        "flashlight", "dnd", "rotation", "airplane", "battery",
        "hotspot", "darkmode", "ui_mode_night", "location", "nfc",
        "alarm", "cast", "screenrecord", "sound", "mute"
    );

    private final Context ctx;
    private final ModeListener modeListener;
    private final LinearLayout headerRow;
    private final LinearLayout bodyContent;
    private final QsScrollView scroller;
    private final BrightnessBar brightnessBar;
    private final MediaCard mediaCard;
    private final LinearLayout gridContainer;
    private final TextView modeChip;
    private final View settingsBtn;
    private final View powerBtn;
    private final View clockCol;
    private final View handleView;

    private final Map<String, TileView> tileViews = new HashMap<String, TileView>();
    private final List<String> renderedOrder = new ArrayList<String>();
    private boolean samsungMode = false;

    PanelView(final Context c, ModeListener listener) {
        super(c);
        this.ctx = c;
        this.modeListener = listener;
        setOrientation(VERTICAL);
        setClickable(true);
        setBackgroundColor(Theme.SCRIM);

        int topPad = Theme.statusBarHeight(c) + Theme.dp(c, 4);
        setPadding(Theme.dp(c, 16), topPad, Theme.dp(c, 16), Theme.dp(c, 8));

        // 1. Header: Clock + Date | Settings | Power | Stock/AOSP toggle
        headerRow = new LinearLayout(c);
        headerRow.setOrientation(HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout cc = new LinearLayout(c);
        cc.setOrientation(VERTICAL);
        TextClock clock = new TextClock(c);
        clock.setTypeface(Theme.FONT_MEDIUM);
        clock.setTextSize(28);
        clock.setTextColor(Theme.ON_SURFACE);
        cc.addView(clock, new LayoutParams(-2, -2));

        TextClock date = new TextClock(c);
        date.setFormat12Hour("EEE, MMM d");
        date.setFormat24Hour("EEE, MMM d");
        date.setTypeface(Theme.FONT_REGULAR);
        date.setTextSize(12.5f);
        date.setTextColor(Theme.ON_SURFACE_MUTED);
        cc.addView(date, new LayoutParams(-2, -2));
        clockCol = cc;
        headerRow.addView(clockCol, new LayoutParams(0, -2, 1f));

        settingsBtn = headerIconBtn(c, Icons.SETTINGS, new OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings();
            }
        });
        LayoutParams iconLp = new LayoutParams(Theme.dp(c, 36), Theme.dp(c, 36));
        iconLp.rightMargin = Theme.dp(c, 6);
        headerRow.addView(settingsBtn, iconLp);

        powerBtn = headerIconBtn(c, Icons.POWER, new OnClickListener() {
            @Override
            public void onClick(View v) {
                openPowerMenu();
            }
        });
        LayoutParams pwrLp = new LayoutParams(Theme.dp(c, 36), Theme.dp(c, 36));
        pwrLp.rightMargin = Theme.dp(c, 8);
        headerRow.addView(powerBtn, pwrLp);

        modeChip = new TextView(c);
        modeChip.setText("Stock");
        modeChip.setTypeface(Theme.FONT_MEDIUM);
        modeChip.setTextSize(12f);
        modeChip.setTextColor(Theme.ON_SURFACE);
        modeChip.setGravity(Gravity.CENTER);
        modeChip.setPadding(Theme.dp(c, 13), 0, Theme.dp(c, 13), 0);
        modeChip.setBackground(Theme.rippleRounded(c, Theme.SURFACE_ALT, Theme.RADIUS_CHIP, Theme.RIPPLE_LIGHT));
        Theme.attachPressScale(modeChip, 0.94f);
        modeChip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setSamsungMode(!samsungMode);
            }
        });
        headerRow.addView(modeChip, new LayoutParams(-2, Theme.dp(c, 34)));

        LayoutParams headerLp = new LayoutParams(-1, -2);
        headerLp.bottomMargin = Theme.dp(c, 12);
        addView(headerRow, headerLp);

        // 2. Scrollable body with touch-claim support for One UI shade
        scroller = new QsScrollView(c);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        scroller.setFillViewport(false);
        scroller.setClipToPadding(false);
        scroller.setPadding(0, 0, 0, Theme.dp(c, 18));

        bodyContent = new LinearLayout(c);
        bodyContent.setOrientation(VERTICAL);

        brightnessBar = new BrightnessBar(c);
        LayoutParams brightLp = new LayoutParams(-1, -2);
        brightLp.bottomMargin = Theme.dp(c, 12);
        bodyContent.addView(brightnessBar, brightLp);

        mediaCard = new MediaCard(c);
        LayoutParams mediaLp = new LayoutParams(-1, -2);
        mediaLp.bottomMargin = Theme.dp(c, 12);
        bodyContent.addView(mediaCard, mediaLp);

        gridContainer = new LinearLayout(c);
        gridContainer.setOrientation(VERTICAL);
        bodyContent.addView(gridContainer, new LayoutParams(-1, -2));

        scroller.addView(bodyContent, new FrameLayout.LayoutParams(-1, -2));
        addView(scroller, new LayoutParams(-1, 0, 1f));

        // 3. Subtle bottom Pixel pill handle
        LinearLayout footer = new LinearLayout(c);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, Theme.dp(c, 8), 0, Theme.dp(c, 4));
        handleView = new View(c);
        handleView.setBackground(Theme.rounded(c, 0x4DECEEF2, 2));
        footer.addView(handleView, new LayoutParams(Theme.dp(c, 36), Theme.dp(c, 4)));
        addView(footer, new LayoutParams(-1, -2));
    }

    boolean isSamsungMode() {
        return samsungMode;
    }

    private void setSamsungMode(boolean enabled) {
        samsungMode = enabled;
        setBackgroundColor(enabled ? 0x00000000 : Theme.SCRIM);
        setClickable(!enabled);
        headerRow.setGravity(enabled ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        clockCol.setVisibility(enabled ? View.GONE : View.VISIBLE);
        settingsBtn.setVisibility(enabled ? View.GONE : View.VISIBLE);
        powerBtn.setVisibility(enabled ? View.GONE : View.VISIBLE);
        scroller.setVisibility(enabled ? View.GONE : View.VISIBLE);
        handleView.setVisibility(enabled ? View.GONE : View.VISIBLE);
        modeChip.setText(enabled ? "AOSP" : "Stock");
        modeChip.setBackground(Theme.rippleRounded(
            ctx,
            enabled ? Theme.ACCENT : Theme.SURFACE_ALT,
            Theme.RADIUS_CHIP,
            enabled ? Theme.RIPPLE_DARK : Theme.RIPPLE_LIGHT
        ));
        modeChip.setTextColor(enabled ? Theme.ON_ACCENT : Theme.ON_SURFACE);

        if (modeListener != null) modeListener.onModeChanged(enabled);
    }

    void onPanelActivated() {
        brightnessBar.startObserving();
        mediaCard.startListening();
    }

    void onPanelDeactivated() {
        brightnessBar.stopObserving();
        mediaCard.stopListening();
    }

    void onPanelVisibilityChanged(boolean visible) {
        if (visible && !samsungMode) {
            brightnessBar.syncFromSystem();
            mediaCard.refreshSessions();
            Theme.fadeIn(this, 160);
        } else if (!visible) {
            animate().cancel();
            setVisibility(View.INVISIBLE);
            setAlpha(1f);
            setTranslationY(0f);
        }
    }

    void updateTiles(Map<String, Object> tilesSnapshot, boolean animate) {
        List<String> validSpecs = new ArrayList<String>();
        Map<String, Object> stateMap = new HashMap<String, Object>();

        for (Map.Entry<String, Object> entry : tilesSnapshot.entrySet()) {
            String spec = entry.getKey();
            Object tile = entry.getValue();
            try {
                Object state = XposedHelpers.callMethod(tile, "getState");
                Object label = safeField(state, "label");
                if (label != null && label.toString().trim().length() > 0) {
                    validSpecs.add(spec);
                    stateMap.put(spec, state);
                }
            } catch (Throwable ignored) {}
        }

        List<String> ordered = sortByPriority(validSpecs);
        boolean orderChanged = !ordered.equals(renderedOrder);

        if (orderChanged) {
            rebuildGrid(ordered);
            renderedOrder.clear();
            renderedOrder.addAll(ordered);
        }

        for (String spec : ordered) {
            TileView tv = tileViews.get(spec);
            Object tile = tilesSnapshot.get(spec);
            Object state = stateMap.get(spec);
            if (tv != null && tile != null && state != null) {
                tv.bind(tile, state, animate && !orderChanged);
            }
        }
    }

    private void rebuildGrid(List<String> orderedSpecs) {
        gridContainer.removeAllViews();
        int count = orderedSpecs.size();
        int rowHeight = Theme.dp(ctx, 64);
        int gap = Theme.dp(ctx, 4);

        LinearLayout row = null;
        int padded = count + (count % 2);
        for (int i = 0; i < padded; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(ctx);
                row.setOrientation(HORIZONTAL);
                gridContainer.addView(row, new LayoutParams(-1, -2));
            }
            View cell;
            if (i < count) {
                String spec = orderedSpecs.get(i);
                TileView tv = tileViews.get(spec);
                if (tv == null) {
                    tv = new TileView(ctx);
                    tileViews.put(spec, tv);
                } else if (tv.getParent() instanceof LinearLayout) {
                    ((LinearLayout) tv.getParent()).removeView(tv);
                }
                cell = tv;
            } else {
                cell = new View(ctx);
            }

            LayoutParams lp = new LayoutParams(0, rowHeight, 1f);
            lp.setMargins(i % 2 == 0 ? 0 : gap, gap, i % 2 == 0 ? gap : 0, gap);
            row.addView(cell, lp);
        }
    }

    private static List<String> sortByPriority(List<String> specs) {
        List<String> result = new ArrayList<String>();
        List<String> remaining = new ArrayList<String>(specs);

        for (String key : PRIORITY_SPECS) {
            for (int i = remaining.size() - 1; i >= 0; i--) {
                String spec = remaining.get(i);
                if (spec.toLowerCase().contains(key)) {
                    result.add(spec);
                    remaining.remove(i);
                    break;
                }
            }
        }
        result.addAll(remaining);
        return result;
    }

    private void openSettings() {
        try {
            ctx.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            XposedHelpers.callMethod(ctx.getSystemService("statusbar"), "collapsePanels");
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS openSettings failed: " + t);
        }
    }

    private void openPowerMenu() {
        try {
            Object statusBar = ctx.getSystemService("statusbar");
            try {
                XposedHelpers.callMethod(statusBar, "collapsePanels");
            } catch (Throwable ignored) {}
            Intent i = new Intent("android.intent.action.GLOBAL_ACTIONS");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS openPowerMenu fallback: " + t);
        }
    }

    private static FrameLayout headerIconBtn(Context c, int iconKind, OnClickListener click) {
        FrameLayout btn = new FrameLayout(c);
        btn.setBackground(Theme.rippleRounded(c, Theme.SURFACE_ALT, 18, Theme.RIPPLE_LIGHT));
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(Icons.make(c, iconKind, Theme.ON_SURFACE, 18));
        btn.addView(iv, new FrameLayout.LayoutParams(Theme.dp(c, 18), Theme.dp(c, 18), Gravity.CENTER));
        Theme.attachPressScale(btn, 0.88f);
        btn.setOnClickListener(click);
        return btn;
    }

    private static Object safeField(Object o, String name) {
        if (o == null) return null;
        try {
            return XposedHelpers.getObjectField(o, name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * ScrollView that claims vertical touch gestures from Samsung's shade parent
     * whenever content can scroll, preventing the shade from stealing drags.
     */
    private static final class QsScrollView extends ScrollView {
        private final int touchSlop;
        private float downY;

        QsScrollView(Context c) {
            super(c);
            touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            ViewParent p = getParent();
            if (action == MotionEvent.ACTION_DOWN) {
                downY = ev.getY();
                if (p != null && (canScrollVertically(1) || canScrollVertically(-1))) {
                    p.requestDisallowInterceptTouchEvent(true);
                }
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dy = ev.getY() - downY;
                boolean draggingUp = dy < -touchSlop;
                boolean draggingDown = dy > touchSlop;
                boolean canScroll = (draggingUp && canScrollVertically(1))
                    || (draggingDown && canScrollVertically(-1));
                if (p != null) {
                    p.requestDisallowInterceptTouchEvent(canScroll);
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (p != null) p.requestDisallowInterceptTouchEvent(false);
            }
            return super.dispatchTouchEvent(ev);
        }
    }
}
