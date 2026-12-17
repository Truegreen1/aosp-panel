package dev.aospqs;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.OvershootInterpolator;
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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Material You / Pixel OS (Android 16 QPR1) Quick Settings panel for One UI 9.
 * Adapts to the phone's active color palette, differentiates scrolling from shade dismissal,
 * and supports real long-press drag-to-reorder and drag-edge resizing in Edit Mode.
 */
final class PanelView extends LinearLayout implements TileView.EditCallbacks {
    interface ModeListener {
        void onModeChanged(boolean samsungStock);
    }

    private static final String PREFS_NAME = "aospqs_layout";
    private static final String PREF_ITEMS = "items_v1";

    private static final List<String> DEFAULT_PRIORITY = Arrays.asList(
        "wifi", "internet",
        "bt", "bluetooth",
        "darkmode", "ui_mode_night", "cell", "mobiledata",
        "flashlight",
        "dnd",
        "alarm", "rotation", "airplane", "battery",
        "hotspot", "location", "nfc", "cast", "screenrecord", "sound", "mute"
    );

    private static final List<String> EXTRA_SPECS = Arrays.asList(
        "wifi", "bt", "cell", "flashlight", "dnd", "rotation", "airplane",
        "battery", "hotspot", "location", "nfc", "ui_mode_night", "darkmode",
        "alarm", "cast", "screenrecord", "cameratoggle", "mictoggle",
        "color_correction", "inversion", "night", "saver", "reduce_brightness",
        "qr_code_scanner", "onehanded", "font_scaling", "hearing_devices",
        "wallet", "controls", "SoundMode", "BlueLightFilter", "Nfc", "Hotspot",
        "UltraPowerSaving", "PowerSaving", "Sync", "Aod", "Dolby", "SmartStay",
        "ScreenCapture", "ScreenRecorder", "EdgeLighting"
    );

    static final class LayoutItem {
        final String spec;
        boolean compact;

        LayoutItem(String spec, boolean compact) {
            this.spec = spec;
            this.compact = compact;
        }
    }

    private final Context ctx;
    private final ModeListener modeListener;
    private final SharedPreferences prefs;

    private final LinearLayout headerRow;
    private final LinearLayout normalHeaderRight;
    private final LinearLayout editHeaderRight;
    private final TextView editTitle;
    private final TextClock clockView;
    private final TextClock dateView;
    private final View clockCol;
    private final QsScrollView scroller;
    private final LinearLayout bodyContent;
    private final BrightnessBar brightnessBar;
    private final MediaCard mediaCard;
    private final LinearLayout gridContainer;
    private final LinearLayout availableSection;
    private final LinearLayout availableGrid;
    private final TextView modeChip;
    private final TextView doneChip;
    private final TextView resetChip;
    private final View handleView;
    private GradientDrawable backdrop;

    private final Map<String, TileView> tileViews = new HashMap<String, TileView>();
    private final Map<String, Object> latestTiles = new HashMap<String, Object>();
    private final List<LayoutItem> activeLayout = new ArrayList<LayoutItem>();
    private Object qsFactory;
    private String lastLayoutSig = "";
    private boolean samsungMode = false;
    private boolean editMode = false;

    // Live drag-and-drop state
    private String draggingSpec = null;
    private long lastSwapMs = 0L;

    // Smart scroll-vs-dismiss state
    private final int touchSlop;
    private float dismissStartY = 0f;
    private float dismissStartX = 0f;
    private boolean dismissing = false;

    PanelView(final Context c, ModeListener listener) {
        super(c);
        this.ctx = c;
        this.modeListener = listener;
        this.prefs = c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();

        Theme.refreshDynamicPalette(c);

        setOrientation(VERTICAL);
        setClickable(true);
        setClipChildren(false);
        rebuildBackdrop();

        int topPad = Theme.statusBarHeight(c) + Theme.dp(c, 4);
        setPadding(Theme.dp(c, 16), topPad, Theme.dp(c, 16), Theme.dp(c, 8));

        // 1. Header
        headerRow = new LinearLayout(c);
        headerRow.setOrientation(HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout cc = new LinearLayout(c);
        cc.setOrientation(VERTICAL);
        clockView = new TextClock(c);
        clockView.setTypeface(Theme.FONT_MEDIUM);
        clockView.setTextSize(30);
        clockView.setTextColor(Theme.ON_SURFACE);
        cc.addView(clockView, new LayoutParams(-2, -2));

        dateView = new TextClock(c);
        dateView.setFormat12Hour("EEE, d MMM");
        dateView.setFormat24Hour("EEE, d MMM");
        dateView.setTypeface(Theme.FONT_REGULAR);
        dateView.setTextSize(13f);
        dateView.setTextColor(Theme.ON_SURFACE_MUTED);
        cc.addView(dateView, new LayoutParams(-2, -2));
        clockCol = cc;
        headerRow.addView(clockCol, new LayoutParams(0, -2, 1f));

        editTitle = new TextView(c);
        editTitle.setText("Edit tiles");
        editTitle.setTypeface(Theme.FONT_MEDIUM);
        editTitle.setTextSize(20f);
        editTitle.setTextColor(Theme.ON_SURFACE);
        editTitle.setVisibility(View.GONE);
        headerRow.addView(editTitle, new LayoutParams(0, -2, 1f));

        normalHeaderRight = new LinearLayout(c);
        normalHeaderRight.setOrientation(HORIZONTAL);
        normalHeaderRight.setGravity(Gravity.CENTER_VERTICAL);

        View editBtn = headerIconBtn(c, Icons.EDIT, new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                setEditMode(true);
            }
        });
        LayoutParams editLp = new LayoutParams(Theme.dp(c, 36), Theme.dp(c, 36));
        editLp.rightMargin = Theme.dp(c, 6);
        normalHeaderRight.addView(editBtn, editLp);

        View settingsBtn = headerIconBtn(c, Icons.SETTINGS, new OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings();
            }
        });
        LayoutParams setLp = new LayoutParams(Theme.dp(c, 36), Theme.dp(c, 36));
        setLp.rightMargin = Theme.dp(c, 6);
        normalHeaderRight.addView(settingsBtn, setLp);

        View powerBtn = headerIconBtn(c, Icons.POWER, new OnClickListener() {
            @Override
            public void onClick(View v) {
                openPowerMenu();
            }
        });
        LayoutParams pwrLp = new LayoutParams(Theme.dp(c, 36), Theme.dp(c, 36));
        pwrLp.rightMargin = Theme.dp(c, 8);
        normalHeaderRight.addView(powerBtn, pwrLp);

        modeChip = new TextView(c);
        modeChip.setText("Stock");
        modeChip.setTypeface(Theme.FONT_MEDIUM);
        modeChip.setTextSize(12f);
        modeChip.setTextColor(Theme.ON_SURFACE);
        modeChip.setGravity(Gravity.CENTER);
        modeChip.setPadding(Theme.dp(c, 12), 0, Theme.dp(c, 12), 0);
        modeChip.setBackground(Theme.rippleGlass(c, Theme.SURFACE_ALT, Theme.RADIUS_CHIP, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));
        Theme.attachPressScale(modeChip, 0.93f);
        modeChip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setSamsungMode(!samsungMode);
            }
        });
        normalHeaderRight.addView(modeChip, new LayoutParams(-2, Theme.dp(c, 34)));
        headerRow.addView(normalHeaderRight, new LayoutParams(-2, -2));

        editHeaderRight = new LinearLayout(c);
        editHeaderRight.setOrientation(HORIZONTAL);
        editHeaderRight.setGravity(Gravity.CENTER_VERTICAL);
        editHeaderRight.setVisibility(View.GONE);

        resetChip = new TextView(c);
        resetChip.setText("Reset");
        resetChip.setTypeface(Theme.FONT_MEDIUM);
        resetChip.setTextSize(12.5f);
        resetChip.setTextColor(Theme.ON_SURFACE);
        resetChip.setGravity(Gravity.CENTER);
        resetChip.setPadding(Theme.dp(c, 14), 0, Theme.dp(c, 14), 0);
        resetChip.setBackground(Theme.rippleGlass(c, Theme.SURFACE_ALT, Theme.RADIUS_CHIP, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));
        Theme.attachPressScale(resetChip, 0.93f);
        resetChip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                resetLayoutToDefault();
            }
        });
        LayoutParams rstLp = new LayoutParams(-2, Theme.dp(c, 34));
        rstLp.rightMargin = Theme.dp(c, 8);
        editHeaderRight.addView(resetChip, rstLp);

        doneChip = new TextView(c);
        doneChip.setText("Done");
        doneChip.setTypeface(Theme.FONT_MEDIUM);
        doneChip.setTextSize(12.5f);
        doneChip.setTextColor(Theme.ON_ACCENT);
        doneChip.setGravity(Gravity.CENTER);
        doneChip.setPadding(Theme.dp(c, 16), 0, Theme.dp(c, 16), 0);
        doneChip.setBackground(Theme.rippleRounded(c, Theme.ACCENT, Theme.RADIUS_CHIP, Theme.RIPPLE_DARK));
        Theme.attachPressScale(doneChip, 0.93f);
        doneChip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                setEditMode(false);
            }
        });
        editHeaderRight.addView(doneChip, new LayoutParams(-2, Theme.dp(c, 34)));
        headerRow.addView(editHeaderRight, new LayoutParams(-2, -2));

        LayoutParams headerLp = new LayoutParams(-1, -2);
        headerLp.bottomMargin = Theme.dp(c, 14);
        addView(headerRow, headerLp);

        // 2. Scrollable body
        scroller = new QsScrollView(c);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        scroller.setFillViewport(false);
        scroller.setClipToPadding(false);
        scroller.setClipChildren(false);
        scroller.setPadding(0, 0, 0, Theme.dp(c, 22));

        bodyContent = new LinearLayout(c);
        bodyContent.setOrientation(VERTICAL);
        bodyContent.setClipChildren(false);

        brightnessBar = new BrightnessBar(c);
        LayoutParams brightLp = new LayoutParams(-1, -2);
        brightLp.bottomMargin = Theme.dp(c, 14);
        bodyContent.addView(brightnessBar, brightLp);

        gridContainer = new LinearLayout(c);
        gridContainer.setOrientation(VERTICAL);
        gridContainer.setClipChildren(false);
        bodyContent.addView(gridContainer, new LayoutParams(-1, -2));

        availableSection = new LinearLayout(c);
        availableSection.setOrientation(VERTICAL);
        availableSection.setVisibility(View.GONE);
        LayoutParams avSecLp = new LayoutParams(-1, -2);
        avSecLp.topMargin = Theme.dp(c, 18);

        TextView avHint = new TextView(c);
        avHint.setText("Hold & drag to move  \u00b7  Drag edge pill to resize");
        avHint.setTypeface(Theme.FONT_MEDIUM);
        avHint.setTextSize(11.5f);
        avHint.setTextColor(Theme.ON_SURFACE_MUTED);
        avHint.setPadding(Theme.dp(c, 4), 0, 0, Theme.dp(c, 10));
        availableSection.addView(avHint, new LayoutParams(-1, -2));

        availableGrid = new LinearLayout(c);
        availableGrid.setOrientation(VERTICAL);
        availableSection.addView(availableGrid, new LayoutParams(-1, -2));

        bodyContent.addView(availableSection, avSecLp);

        mediaCard = new MediaCard(c);
        LayoutParams mediaLp = new LayoutParams(-1, -2);
        mediaLp.topMargin = Theme.dp(c, 14);
        bodyContent.addView(mediaCard, mediaLp);

        scroller.addView(bodyContent, new FrameLayout.LayoutParams(-1, -2));
        addView(scroller, new LayoutParams(-1, 0, 1f));

        // 3. Bottom handle (always closes the shade when swiped up)
        LinearLayout footer = new LinearLayout(c);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, Theme.dp(c, 14), 0, Theme.dp(c, 10));
        handleView = new View(c);
        handleView.setBackground(Theme.rounded(c, 0x77FFFFFF, 2));
        footer.addView(handleView, new LayoutParams(Theme.dp(c, 42), Theme.dp(c, 4)));
        footer.setOnTouchListener(new OnTouchListener() {
            float startY;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    startY = e.getRawY();
                    return true;
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    if (startY - e.getRawY() > touchSlop) {
                        dismissPanelAnimated();
                    }
                    return true;
                }
                return false;
            }
        });
        addView(footer, new LayoutParams(-1, -2));
    }

    private void rebuildBackdrop() {
        int base = Theme.SCRIM & 0x00FFFFFF;
        backdrop = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { (0x48 << 24) | base, (0x18 << 24) | base, (0x3A << 24) | base }
        );
        if (!samsungMode) setBackground(backdrop);
    }

    private void applyLivePalette() {
        Theme.refreshDynamicPalette(ctx);
        rebuildBackdrop();
        clockView.setTextColor(Theme.ON_SURFACE);
        dateView.setTextColor(Theme.ON_SURFACE_MUTED);
        editTitle.setTextColor(Theme.ON_SURFACE);
        doneChip.setTextColor(Theme.ON_ACCENT);
        doneChip.setBackground(Theme.rippleRounded(ctx, Theme.ACCENT, Theme.RADIUS_CHIP, Theme.RIPPLE_DARK));
        resetChip.setTextColor(Theme.ON_SURFACE);
        resetChip.setBackground(Theme.rippleGlass(ctx, Theme.SURFACE_ALT, Theme.RADIUS_CHIP, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));
        if (!samsungMode) {
            modeChip.setTextColor(Theme.ON_SURFACE);
            modeChip.setBackground(Theme.rippleGlass(ctx, Theme.SURFACE_ALT, Theme.RADIUS_CHIP, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));
        }
        brightnessBar.syncFromSystem();
        bindVisibleTiles(false);
    }

    void setQsFactory(Object factory) {
        if (factory != null) this.qsFactory = factory;
    }

    boolean isSamsungMode() {
        return samsungMode;
    }

    private void dismissPanelAnimated() {
        if (dismissing) return;
        dismissing = true;
        animate()
            .translationY(-Theme.dpf(ctx, 26))
            .alpha(0f)
            .setDuration(140)
            .withEndAction(new Runnable() {
                @Override
                public void run() {
                    collapseShade();
                    setTranslationY(0f);
                    setAlpha(1f);
                    dismissing = false;
                }
            })
            .start();
    }

    private void collapseShade() {
        try {
            XposedHelpers.callMethod(ctx.getSystemService("statusbar"), "collapsePanels");
        } catch (Throwable ignored) {}
    }

    private void setSamsungMode(boolean enabled) {
        if (enabled && editMode) setEditMode(false);
        samsungMode = enabled;
        setBackground(enabled ? null : backdrop);
        setClickable(!enabled);
        headerRow.setGravity(enabled ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        clockCol.setVisibility(enabled ? View.GONE : View.VISIBLE);
        normalHeaderRight.setVisibility(View.VISIBLE);
        for (int i = 0; i < normalHeaderRight.getChildCount(); i++) {
            View child = normalHeaderRight.getChildAt(i);
            if (child != modeChip) child.setVisibility(enabled ? View.GONE : View.VISIBLE);
        }
        scroller.setVisibility(enabled ? View.GONE : View.VISIBLE);
        handleView.setVisibility(enabled ? View.GONE : View.VISIBLE);
        modeChip.setText(enabled ? "AOSP" : "Stock");
        modeChip.setBackground(enabled
            ? Theme.rippleRounded(ctx, Theme.ACCENT, Theme.RADIUS_CHIP, Theme.RIPPLE_DARK)
            : Theme.rippleGlass(ctx, Theme.SURFACE_ALT, Theme.RADIUS_CHIP, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));
        modeChip.setTextColor(enabled ? Theme.ON_ACCENT : Theme.ON_SURFACE);

        if (modeListener != null) modeListener.onModeChanged(enabled);
    }

    private void setEditMode(boolean enable) {
        if (editMode == enable) return;
        editMode = enable;
        draggingSpec = null;

        clockCol.setVisibility(enable ? View.GONE : View.VISIBLE);
        normalHeaderRight.setVisibility(enable ? View.GONE : View.VISIBLE);
        editTitle.setVisibility(enable ? View.VISIBLE : View.GONE);
        editHeaderRight.setVisibility(enable ? View.VISIBLE : View.GONE);
        brightnessBar.setVisibility(enable ? View.GONE : View.VISIBLE);
        availableSection.setVisibility(enable ? View.VISIBLE : View.GONE);

        if (enable) {
            mediaCard.setVisibility(View.GONE);
            rebuildAll(true);
            renderAvailablePool();
        } else {
            rebuildAll(false);
            mediaCard.refreshSessions();
        }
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
            applyLivePalette();
            mediaCard.refreshSessions();
            animateOpen();
        } else if (!visible) {
            if (editMode) setEditMode(false);
            dismissing = false;
            animate().cancel();
            setVisibility(View.INVISIBLE);
            setAlpha(1f);
            setTranslationY(0f);
        }
    }

    private void animateOpen() {
        animate().cancel();
        setAlpha(0f);
        setTranslationY(0f);
        setVisibility(View.VISIBLE);
        animate().alpha(1f).setDuration(150).start();

        Theme.overshootIn(headerRow, 0, 280, 18);

        brightnessBar.animate().cancel();
        brightnessBar.setAlpha(0f);
        brightnessBar.setScaleX(0.92f);
        brightnessBar.setTranslationY(-Theme.dpf(ctx, 16));
        brightnessBar.animate()
            .alpha(1f).scaleX(1f).translationY(0f)
            .setStartDelay(22).setDuration(330)
            .setInterpolator(new OvershootInterpolator(1.38f)).start();

        long delay = 48;
        for (int i = 0; i < gridContainer.getChildCount(); i++) {
            View row = gridContainer.getChildAt(i);
            row.animate().cancel();
            row.setAlpha(0f);
            row.setTranslationY(-Theme.dpf(ctx, 26));
            row.setScaleX(0.95f);
            row.setScaleY(0.95f);
            row.animate()
                .alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(delay).setDuration(350)
                .setInterpolator(new OvershootInterpolator(1.42f)).start();
            delay += 22;
        }

        if (mediaCard.getVisibility() == View.VISIBLE) {
            mediaCard.animate().cancel();
            mediaCard.setAlpha(0f);
            mediaCard.setTranslationY(Theme.dpf(ctx, 22));
            mediaCard.setScaleX(0.96f);
            mediaCard.setScaleY(0.96f);
            mediaCard.animate()
                .alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(delay).setDuration(380)
                .setInterpolator(new OvershootInterpolator(1.25f)).start();
        }
    }

    void updateTiles(Map<String, Object> tilesSnapshot, boolean animate) {
        for (Map.Entry<String, Object> entry : tilesSnapshot.entrySet()) {
            try {
                Object state = XposedHelpers.callMethod(entry.getValue(), "getState");
                Object label = safeField(state, "label");
                if (label != null && label.toString().trim().length() > 0) {
                    latestTiles.put(entry.getKey(), entry.getValue());
                }
            } catch (Throwable ignored) {}
        }

        if (activeLayout.isEmpty()) loadOrInitLayout();

        String sig = buildLayoutSig();
        if (!sig.equals(lastLayoutSig)) {
            rebuildAll(false);
            lastLayoutSig = sig;
        } else {
            bindVisibleTiles(animate);
        }

        if (editMode) renderAvailablePool();
    }

    private void loadOrInitLayout() {
        activeLayout.clear();
        String saved = prefs.getString(PREF_ITEMS, null);
        if (saved != null && saved.trim().length() > 0) {
            for (String token : saved.split(",")) {
                int sep = token.lastIndexOf(':');
                if (sep <= 0) continue;
                String spec = token.substring(0, sep);
                boolean compact = "c".equals(token.substring(sep + 1));
                activeLayout.add(new LayoutItem(spec, compact));
            }
        }
        if (activeLayout.isEmpty()) initDefaultLayout();
    }

    private void initDefaultLayout() {
        activeLayout.clear();
        List<String> sorted = sortByPriority(new ArrayList<String>(latestTiles.keySet()));
        for (int i = 0; i < sorted.size(); i++) {
            boolean compact = !(i == 0 || i == 1 || i == 4);
            activeLayout.add(new LayoutItem(sorted.get(i), compact));
        }
    }

    private void resetLayoutToDefault() {
        prefs.edit().remove(PREF_ITEMS).apply();
        initDefaultLayout();
        saveLayout();
        rebuildAll(true);
        renderAvailablePool();
    }

    private void saveLayout() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < activeLayout.size(); i++) {
            if (i > 0) sb.append(',');
            LayoutItem it = activeLayout.get(i);
            sb.append(it.spec).append(':').append(it.compact ? 'c' : 'w');
        }
        prefs.edit().putString(PREF_ITEMS, sb.toString()).apply();
        lastLayoutSig = buildLayoutSig();
    }

    private String buildLayoutSig() {
        StringBuilder sb = new StringBuilder();
        for (LayoutItem it : activeLayout) {
            if (!latestTiles.containsKey(it.spec)) continue;
            sb.append(it.spec).append(it.compact ? 'c' : 'w').append('|');
        }
        return sb.toString();
    }

    // --- TileView.EditCallbacks (Pixel OS drag-and-drop & resize!) ---
    @Override
    public void onRemove(String spec) {
        for (int i = 0; i < activeLayout.size(); i++) {
            if (activeLayout.get(i).spec.equals(spec)) {
                activeLayout.remove(i);
                break;
            }
        }
        saveLayout();
        rebuildAll(false);
        renderAvailablePool();
    }

    @Override
    public void onToggleSize(String spec) {
        for (LayoutItem it : activeLayout) {
            if (it.spec.equals(spec)) {
                it.compact = !it.compact;
                break;
            }
        }
        saveLayout();
        rebuildAll(false);
    }

    @Override
    public void onDragStart(TileView view, String spec, float rawX, float rawY) {
        draggingSpec = spec;
        lastSwapMs = 0L;
    }

    @Override
    public void onDragMove(float rawX, float rawY) {
        if (draggingSpec == null) return;
        long now = System.currentTimeMillis();
        if (now - lastSwapMs < 180L) return;

        // Find the tile currently under the user's finger
        int[] loc = new int[2];
        for (int r = 0; r < gridContainer.getChildCount(); r++) {
            View rowV = gridContainer.getChildAt(r);
            if (!(rowV instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout) rowV;
            for (int c = 0; c < row.getChildCount(); c++) {
                View child = row.getChildAt(c);
                if (!(child instanceof TileView)) continue;
                TileView target = (TileView) child;
                String targetSpec = target.getSpec();
                if (targetSpec.equals(draggingSpec)) continue;
                target.getLocationOnScreen(loc);
                if (rawX >= loc[0] && rawX <= loc[0] + target.getWidth()
                    && rawY >= loc[1] && rawY <= loc[1] + target.getHeight()) {
                    swapSpecs(draggingSpec, targetSpec);
                    target.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    lastSwapMs = now;
                    return;
                }
            }
        }
    }

    @Override
    public void onDragEnd() {
        draggingSpec = null;
        saveLayout();
    }

    private void swapSpecs(String a, String b) {
        int ia = -1, ib = -1;
        for (int i = 0; i < activeLayout.size(); i++) {
            String s = activeLayout.get(i).spec;
            if (s.equals(a)) ia = i;
            if (s.equals(b)) ib = i;
        }
        if (ia < 0 || ib < 0 || ia == ib) return;
        LayoutItem moving = activeLayout.remove(ia);
        activeLayout.add(ib, moving);
        rebuildAll(false);
    }

    private void rebuildAll(boolean bounce) {
        gridContainer.removeAllViews();
        int gap = Theme.dp(ctx, 5);
        int rowH = Theme.dp(ctx, 64);

        LinearLayout row = null;
        int used = 0;
        for (LayoutItem item : activeLayout) {
            if (!latestTiles.containsKey(item.spec)) continue;
            int span = item.compact ? 1 : 2;
            if (row == null || used + span > 4) {
                if (row != null && used < 4) {
                    row.addView(new View(ctx), new LayoutParams(0, rowH, 4 - used));
                }
                row = newRow();
                addRow(row, gap);
                used = 0;
            }
            TileView tv = getOrCreateTile(item.spec, item.compact);
            tv.setEditing(editMode);
            LayoutParams lp = new LayoutParams(0, rowH, span);
            lp.setMargins(used == 0 ? 0 : gap, 0, used + span == 4 ? 0 : gap, 0);
            row.addView(tv, lp);
            used += span;
            if (bounce) Theme.overshootIn(tv, 0, 260, 10);
        }
        if (row != null && used < 4) {
            row.addView(new View(ctx), new LayoutParams(0, rowH, 4 - used));
        }
        bindVisibleTiles(false);
    }

    private void bindVisibleTiles(boolean animate) {
        for (LayoutItem item : activeLayout) {
            Object tile = latestTiles.get(item.spec);
            TileView tv = tileViews.get(item.spec);
            if (tile != null && tv != null) {
                try {
                    Object state = XposedHelpers.callMethod(tile, "getState");
                    tv.bind(tile, state, animate);
                } catch (Throwable ignored) {}
            }
        }
    }

    private List<String> discoverAvailableSpecs() {
        Set<String> inUse = new HashSet<String>();
        for (LayoutItem it : activeLayout) inUse.add(it.spec);

        Set<String> candidates = new LinkedHashSet<String>();
        for (String spec : latestTiles.keySet()) {
            if (!inUse.contains(spec)) candidates.add(spec);
        }
        if (qsFactory != null) {
            int resId = ctx.getResources().getIdentifier("quick_settings_tiles_stock", "string", "com.android.systemui");
            if (resId > 0) {
                try {
                    String stock = ctx.getResources().getString(resId);
                    if (stock != null) {
                        for (String s : stock.split(",")) {
                            String trimmed = s.trim();
                            if (trimmed.length() > 0 && !inUse.contains(trimmed)) candidates.add(trimmed);
                        }
                    }
                } catch (Throwable ignored) {}
            }
            for (String extra : EXTRA_SPECS) {
                if (!inUse.contains(extra)) candidates.add(extra);
            }
        }
        return new ArrayList<String>(candidates);
    }

    private Object tryCreateTile(String spec) {
        Object existing = latestTiles.get(spec);
        if (existing != null) return existing;
        if (qsFactory == null) return null;
        try {
            Object created = XposedHelpers.callMethod(qsFactory, "createTile", spec);
            if (created != null) {
                try { XposedHelpers.callMethod(created, "refreshState"); } catch (Throwable ignored) {}
                latestTiles.put(spec, created);
                return created;
            }
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS createTile(" + spec + ") failed: " + t);
        }
        return null;
    }

    private void renderAvailablePool() {
        availableGrid.removeAllViews();
        List<String> pool = discoverAvailableSpecs();

        if (pool.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("All available tiles are in your panel.");
            empty.setTextSize(12.5f);
            empty.setTextColor(Theme.ON_SURFACE_MUTED);
            empty.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 6), 0, Theme.dp(ctx, 6));
            availableGrid.addView(empty);
            return;
        }

        int gap = Theme.dp(ctx, 4);
        LinearLayout row = null;
        for (int i = 0; i < pool.size(); i++) {
            if (i % 2 == 0) {
                row = newRow();
                LayoutParams rlp = new LayoutParams(-1, -2);
                rlp.bottomMargin = gap * 2;
                availableGrid.addView(row, rlp);
            }
            final String spec = pool.get(i);
            Object tile = latestTiles.get(spec);
            View chip = createAvailableChip(spec, tile);
            LayoutParams lp = new LayoutParams(0, Theme.dp(ctx, 48), 1f);
            lp.setMargins(i % 2 == 0 ? 0 : gap, 0, i % 2 == 0 ? gap : 0, 0);
            row.addView(chip, lp);
        }
        if (pool.size() % 2 == 1 && row != null) {
            row.addView(new View(ctx), new LayoutParams(0, Theme.dp(ctx, 48), 1f));
        }
    }

    private View createAvailableChip(final String spec, Object tile) {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(Theme.dp(ctx, 12), 0, Theme.dp(ctx, 10), 0);
        chip.setBackground(Theme.rippleGlass(ctx, Theme.SURFACE, 22, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));

        CharSequence label = prettifySpec(spec);
        if (tile != null) {
            try {
                Object state = XposedHelpers.callMethod(tile, "getState");
                Object lbl = safeField(state, "label");
                if (lbl != null && lbl.toString().trim().length() > 0) label = lbl.toString();

                Object supplier = safeField(state, "iconSupplier");
                Object icon = supplier == null ? null : XposedHelpers.callMethod(supplier, "get");
                if (icon == null) icon = safeField(state, "icon");
                if (icon != null) {
                    Drawable d = (Drawable) XposedHelpers.callMethod(icon, "getDrawable", ctx);
                    if (d != null) {
                        int size = Theme.dp(ctx, 18);
                        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                        Rect old = d.copyBounds();
                        d.setBounds(0, 0, size, size);
                        d.draw(new Canvas(bmp));
                        d.setBounds(old);
                        ImageView iv = new ImageView(ctx);
                        iv.setImageBitmap(bmp);
                        iv.setColorFilter(Theme.ON_SURFACE, PorterDuff.Mode.SRC_IN);
                        LayoutParams ilp = new LayoutParams(size, size);
                        ilp.rightMargin = Theme.dp(ctx, 8);
                        chip.addView(iv, ilp);
                    }
                }
            } catch (Throwable ignored) {}
        }

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTypeface(Theme.FONT_MEDIUM);
        tv.setTextSize(12.5f);
        tv.setTextColor(Theme.ON_SURFACE);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        chip.addView(tv, new LayoutParams(0, -2, 1f));

        ImageView plus = new ImageView(ctx);
        plus.setImageDrawable(Icons.make(ctx, Icons.PLUS, Theme.ACCENT, 16));
        chip.addView(plus, new LayoutParams(Theme.dp(ctx, 16), Theme.dp(ctx, 16)));

        Theme.attachPressScale(chip, 0.94f);
        chip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                Object created = tryCreateTile(spec);
                if (created != null) {
                    activeLayout.add(new LayoutItem(spec, true));
                    saveLayout();
                    rebuildAll(false);
                    renderAvailablePool();
                } else {
                    v.animate().alpha(0.35f).setDuration(150).start();
                }
            }
        });
        return chip;
    }

    private static String prettifySpec(String spec) {
        if (spec == null) return "";
        String s = spec.replace('_', ' ');
        if (s.length() == 0) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private LinearLayout newRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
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
            tv = new TileView(ctx, spec, compact, this);
            tileViews.put(spec, tv);
        } else if (tv.getParent() instanceof LinearLayout) {
            ((LinearLayout) tv.getParent()).removeView(tv);
        }
        return tv;
    }

    private static List<String> sortByPriority(List<String> specs) {
        List<String> result = new ArrayList<String>();
        List<String> remaining = new ArrayList<String>(specs);
        for (String key : DEFAULT_PRIORITY) {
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
            collapseShade();
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS openSettings failed: " + t);
        }
    }

    private void openPowerMenu() {
        try {
            collapseShade();
            Intent i = new Intent("android.intent.action.GLOBAL_ACTIONS");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS openPowerMenu fallback: " + t);
        }
    }

    private static FrameLayout headerIconBtn(Context c, int iconKind, OnClickListener click) {
        FrameLayout btn = new FrameLayout(c);
        btn.setBackground(Theme.rippleGlass(c, Theme.SURFACE_ALT, 18, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));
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
     * Differentiates scrolling vs. closing the shade:
     * - If content CAN scroll in the swipe direction -> lock ancestors and scroll smoothly.
     * - If swiping UP when at bottom (cannot scroll down) -> dismiss the shade cleanly!
     */
    private final class QsScrollView extends ScrollView {
        QsScrollView(Context c) {
            super(c);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (draggingSpec != null) {
                return super.dispatchTouchEvent(ev);
            }
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dismissStartY = ev.getRawY();
                dismissStartX = ev.getRawX();
            } else if (action == MotionEvent.ACTION_MOVE && !editMode) {
                float dy = ev.getRawY() - dismissStartY;
                float dx = Math.abs(ev.getRawX() - dismissStartX);
                boolean vertical = Math.abs(dy) > touchSlop && Math.abs(dy) > dx * 1.25f;
                if (vertical) {
                    if (dy < 0) {
                        // Swiping UP
                        if (canScrollVertically(1)) {
                            Theme.lockAncestors(this, true);
                        } else if (Math.abs(dy) > Theme.dpf(ctx, 56)) {
                            // At bottom with no more content -> close the shade!
                            Theme.lockAncestors(this, false);
                            dismissPanelAnimated();
                            return true;
                        }
                    } else {
                        // Swiping DOWN
                        Theme.lockAncestors(this, canScrollVertically(-1));
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                Theme.lockAncestors(this, false);
            }
            return super.dispatchTouchEvent(ev);
        }
    }
}
