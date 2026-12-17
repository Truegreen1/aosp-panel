package dev.aospqs;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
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
 * Android 16 QPR1 / Material 3 Expressive Quick Settings panel.
 * Features a hybrid 2-wide / (1+1+wide) / 4-compact tile grid,
 * staggered overshoot entrance animations, and ancestor touch locking for scrolling.
 */
final class PanelView extends LinearLayout {
    interface ModeListener {
        void onModeChanged(boolean samsungStock);
    }

    // Priority ordering tuned to the Expressive layout:
    // [0,1] = wide row 0 (Internet, Bluetooth)
    // [2,3] = compact slots row 1 (Mobile data / Dark mode, Flashlight)
    // [4]   = wide slot row 1 (DND / Modes)
    // [5+]  = 4-column compact icon grid
    private static final List<String> PRIORITY_SPECS = Arrays.asList(
        "wifi", "internet",
        "bt", "bluetooth",
        "darkmode", "ui_mode_night", "cell", "mobiledata",
        "flashlight",
        "dnd",
        "alarm", "rotation", "airplane", "battery",
        "hotspot", "location", "nfc", "cast", "screenrecord", "sound", "mute"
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
        clock.setTextSize(30);
        clock.setTextColor(Theme.ON_SURFACE);
        cc.addView(clock, new LayoutParams(-2, -2));

        TextClock date = new TextClock(c);
        date.setFormat12Hour("EEE, d MMM");
        date.setFormat24Hour("EEE, d MMM");
        date.setTypeface(Theme.FONT_REGULAR);
        date.setTextSize(13f);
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
        Theme.attachPressScale(modeChip, 0.93f);
        modeChip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setSamsungMode(!samsungMode);
            }
        });
        headerRow.addView(modeChip, new LayoutParams(-2, Theme.dp(c, 34)));

        LayoutParams headerLp = new LayoutParams(-1, -2);
        headerLp.bottomMargin = Theme.dp(c, 14);
        addView(headerRow, headerLp);

        // 2. Scrollable Expressive body
        scroller = new QsScrollView(c);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        scroller.setFillViewport(false);
        scroller.setClipToPadding(false);
        scroller.setPadding(0, 0, 0, Theme.dp(c, 20));

        bodyContent = new LinearLayout(c);
        bodyContent.setOrientation(VERTICAL);

        brightnessBar = new BrightnessBar(c);
        LayoutParams brightLp = new LayoutParams(-1, -2);
        brightLp.bottomMargin = Theme.dp(c, 14);
        bodyContent.addView(brightnessBar, brightLp);

        gridContainer = new LinearLayout(c);
        gridContainer.setOrientation(VERTICAL);
        bodyContent.addView(gridContainer, new LayoutParams(-1, -2));

        mediaCard = new MediaCard(c);
        LayoutParams mediaLp = new LayoutParams(-1, -2);
        mediaLp.topMargin = Theme.dp(c, 14);
        bodyContent.addView(mediaCard, mediaLp);

        scroller.addView(bodyContent, new FrameLayout.LayoutParams(-1, -2));
        addView(scroller, new LayoutParams(-1, 0, 1f));

        // 3. Bottom handle
        LinearLayout footer = new LinearLayout(c);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, Theme.dp(c, 8), 0, Theme.dp(c, 4));
        handleView = new View(c);
        handleView.setBackground(Theme.rounded(c, 0x4DEAF0EF, 2));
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
            animateOpen();
        } else if (!visible) {
            animate().cancel();
            setVisibility(View.INVISIBLE);
            setAlpha(1f);
            setTranslationY(0f);
        }
    }

    /**
     * Staggered Expressive overshoot drop-in so pulling down feels alive and bouncy.
     */
    private void animateOpen() {
        animate().cancel();
        setAlpha(0f);
        setVisibility(View.VISIBLE);
        animate().alpha(1f).setDuration(170).start();

        Theme.overshootIn(headerRow, 0, 300, 18);
        Theme.overshootIn(brightnessBar, 30, 320, 22);

        long delay = 60;
        for (int i = 0; i < gridContainer.getChildCount(); i++) {
            View row = gridContainer.getChildAt(i);
            Theme.overshootIn(row, delay, 340, 24);
            delay += 26;
        }
        if (mediaCard.getVisibility() == View.VISIBLE) {
            Theme.overshootIn(mediaCard, delay, 360, 22);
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
            rebuildExpressiveGrid(ordered);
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

    /**
     * Builds the Android 16 QPR1 Expressive grid:
     * - Row 0: [wide] [wide]
     * - Row 1: [1x1] [1x1] [wide]
     * - Row 2+: [1x1] [1x1] [1x1] [1x1]
     */
    private void rebuildExpressiveGrid(List<String> specs) {
        gridContainer.removeAllViews();
        int n = specs.size();
        if (n == 0) return;

        int gap = Theme.dp(ctx, 5);
        int idx = 0;

        // Row 0: up to 2 wide tiles
        if (idx < n) {
            LinearLayout row = newRow();
            int end = Math.min(n, idx + 2);
            for (int i = idx; i < end; i++) {
                TileView tv = getOrCreateTile(specs.get(i), false);
                LayoutParams lp = new LayoutParams(0, Theme.dp(ctx, 64), 2f);
                lp.setMargins(i == idx ? 0 : gap, 0, i == end - 1 ? 0 : gap, 0);
                row.addView(tv, lp);
            }
            if (end - idx == 1) {
                row.addView(new View(ctx), new LayoutParams(0, Theme.dp(ctx, 64), 2f));
            }
            addRow(row, gap);
            idx = end;
        }

        // Row 1: [compact] [compact] [wide]
        if (idx < n) {
            LinearLayout row = newRow();
            int remaining = n - idx;
            int rowH = Theme.dp(ctx, 64);

            if (remaining >= 3) {
                TileView c1 = getOrCreateTile(specs.get(idx++), true);
                LayoutParams lp1 = new LayoutParams(0, rowH, 1f);
                lp1.setMargins(0, 0, gap, 0);
                row.addView(c1, lp1);

                TileView c2 = getOrCreateTile(specs.get(idx++), true);
                LayoutParams lp2 = new LayoutParams(0, rowH, 1f);
                lp2.setMargins(gap, 0, gap, 0);
                row.addView(c2, lp2);

                TileView w = getOrCreateTile(specs.get(idx++), false);
                LayoutParams lpw = new LayoutParams(0, rowH, 2f);
                lpw.setMargins(gap, 0, 0, 0);
                row.addView(w, lpw);

                addRow(row, gap);
            }
        }

        // Row 2+: 4-column compact Expressive icon tiles
        while (idx < n) {
            LinearLayout row = newRow();
            int rowH = Theme.dp(ctx, 62);
            for (int col = 0; col < 4; col++) {
                View cell;
                if (idx < n) {
                    cell = getOrCreateTile(specs.get(idx++), true);
                } else {
                    cell = new View(ctx);
                }
                LayoutParams lp = new LayoutParams(0, rowH, 1f);
                lp.setMargins(col == 0 ? 0 : gap, 0, col == 3 ? 0 : gap, 0);
                row.addView(cell, lp);
            }
            addRow(row, gap);
        }
    }

    private LinearLayout newRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private void addRow(LinearLayout row, int gap) {
        LayoutParams lp = new LayoutParams(-1, -2);
        lp.topMargin = gap;
        lp.bottomMargin = gap;
        gridContainer.addView(row, lp);
    }

    private TileView getOrCreateTile(String spec, boolean compact) {
        TileView tv = tileViews.get(spec);
        if (tv == null || tv.isCompact() != compact) {
            tv = new TileView(ctx, compact);
            tileViews.put(spec, tv);
        } else if (tv.getParent() instanceof LinearLayout) {
            ((LinearLayout) tv.getParent()).removeView(tv);
        }
        return tv;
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
     * ScrollView that locks all ancestor ViewParents when vertical scrolling is available.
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
            if (action == MotionEvent.ACTION_DOWN) {
                downY = ev.getY();
                if (canScrollVertically(1) || canScrollVertically(-1)) {
                    Theme.lockAncestors(this, true);
                }
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dy = ev.getY() - downY;
                boolean canScroll = (dy < -touchSlop && canScrollVertically(1))
                    || (dy > touchSlop && canScrollVertically(-1));
                Theme.lockAncestors(this, canScroll);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                Theme.lockAncestors(this, false);
            }
            return super.dispatchTouchEvent(ev);
        }
    }
}
