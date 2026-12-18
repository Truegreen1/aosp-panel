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
import android.view.VelocityTracker;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.animation.DecelerateInterpolator;
import java.util.Locale;
import android.view.ViewConfiguration;
import android.view.animation.AccelerateInterpolator;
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
 * Dynamic Material You Quick Settings panel modeled directly after Android 16 QPR1:
 * - Normal mode: frosted glass over One UI 9 live blur
 * - Edit tiles mode: <- back | Remove pill, Edit tiles header, rounded accent frame
 *   around active tiles (select to show right-edge resize pill, hold & drag to move),
 *   and circular "+" tiles with labels underneath in the Available tray.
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
    private final LinearLayout editTopBar;
    private final LinearLayout editTitleBlock;
    private final TextView editTitle;
    private final TextView editSubtitle;
    private final TextView removeBtn;
    private final TextView resetChip;
    private final TextClock clockView;
    private final TextClock dateView;
    private final View clockCol;
    private final QsScrollView scroller;
    private final LinearLayout bodyContent;
    private final BrightnessBar brightnessBar;
    private final MediaCard mediaCard;
    private final LinearLayout gridFrame;
    private final LinearLayout gridContainer;
    private final LinearLayout availableCard;
    private final LinearLayout availableGrid;
    private final TextView modeChip;
    private final View handleView;
    private GradientDrawable backdrop;

    private final Map<String, TileView> tileViews = new HashMap<String, TileView>();
    private final Map<String, Object> latestTiles = new HashMap<String, Object>();
    private final List<LayoutItem> activeLayout = new ArrayList<LayoutItem>();
    private Object qsFactory;
    private String lastLayoutSig = "";
    private boolean samsungMode = false;
    private boolean editMode = false;
    private String selectedSpec = null;

    private String draggingSpec = null;
    private long lastSwapMs = 0L;
    private final int touchSlop;
    private float dismissStartY = 0f;
    private float dismissStartX = 0f;
    private boolean dismissing = false;
    private boolean shouldShow = false;
    private boolean tracking = false, following = false, followVertical = false, startedOnControl = false;
    private float downX, downY, followBase;
    private VelocityTracker velocity;
    private ScrollView editScroller;
    private final Set<String> badSpecs = new HashSet<String>();
    private boolean poolPending = false;
    private int poolRetries = 0;
    private final Runnable restoreCheck = new Runnable() {
        @Override
        public void run() {
            if (shouldShow && !samsungMode && !dismissing && getVisibility() != View.VISIBLE) animateOpen();
        }
    };

    PanelView(final Context c, ModeListener listener) {
        super(c);
        this.ctx = c;
        this.modeListener = listener;
        this.prefs = c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();

        Theme.refreshDynamicPalette(c);

        setOrientation(VERTICAL);
        setClickable(true);
        setClipChildren(true);
        setClipToPadding(true);
        rebuildBackdrop();

        // Parent sits below status bar already; use a balanced gap below Maroc Telecom
        int topPad = Theme.dp(c, 12);
        setPadding(Theme.dp(c, 16), topPad, Theme.dp(c, 16), Theme.dp(c, 8));

        // 1A. Normal Header
        headerRow = new LinearLayout(c);
        headerRow.setOrientation(HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout cc = new LinearLayout(c);
        cc.setOrientation(VERTICAL);
        clockView = new TextClock(c);
        clockView.setTypeface(Theme.FONT_BOLD);
        clockView.setTextSize(32f);
        clockView.setLetterSpacing(-0.02f);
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

        LayoutParams headerLp = new LayoutParams(-1, -2);
        headerLp.bottomMargin = Theme.dp(c, 14);
        addView(headerRow, headerLp);

        // 1B. Edit Mode Top Bar (matching Android 16 QPR1: <- back | Reset | Remove)
        editTopBar = new LinearLayout(c);
        editTopBar.setOrientation(HORIZONTAL);
        editTopBar.setGravity(Gravity.CENTER_VERTICAL);
        editTopBar.setVisibility(View.GONE);

        View backBtn = headerIconBtn(c, Icons.BACK, new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                setEditMode(false);
            }
        });
        editTopBar.addView(backBtn, new LayoutParams(Theme.dp(c, 38), Theme.dp(c, 38)));

        editTopBar.addView(new View(c), new LayoutParams(0, 1, 1f));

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
        editTopBar.addView(resetChip, rstLp);

        removeBtn = new TextView(c);
        removeBtn.setText("Remove");
        removeBtn.setTypeface(Theme.FONT_MEDIUM);
        removeBtn.setTextSize(12.5f);
        removeBtn.setGravity(Gravity.CENTER);
        removeBtn.setPadding(Theme.dp(c, 16), 0, Theme.dp(c, 16), 0);
        Theme.attachPressScale(removeBtn, 0.93f);
        removeBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selectedSpec != null) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    removeSpec(selectedSpec);
                }
            }
        });
        editTopBar.addView(removeBtn, new LayoutParams(-2, Theme.dp(c, 34)));

        editTopBar.setElevation(Theme.dpf(c, 4));
        LayoutParams etbLp = new LayoutParams(-1, -2);
        etbLp.bottomMargin = Theme.dp(c, 6);
        addView(editTopBar, etbLp);

        // 1C. Edit Mode Title Block ("Edit tiles" + subtitle)
        editTitleBlock = new LinearLayout(c);
        editTitleBlock.setOrientation(VERTICAL);
        editTitleBlock.setVisibility(View.GONE);
        editTitleBlock.setPadding(Theme.dp(c, 4), 0, 0, Theme.dp(c, 12));

        editTitle = new TextView(c);
        editTitle.setText("Edit tiles");
        editTitle.setTypeface(Theme.FONT_MEDIUM);
        editTitle.setTextSize(26f);
        editTitle.setTextColor(Theme.ON_SURFACE);
        editTitleBlock.addView(editTitle, new LayoutParams(-2, -2));

        editSubtitle = new TextView(c);
        editSubtitle.setText("Select tiles to rearrange and resize");
        editSubtitle.setTypeface(Theme.FONT_REGULAR);
        editSubtitle.setTextSize(13f);
        editSubtitle.setTextColor(Theme.ON_SURFACE_MUTED);
        editTitleBlock.addView(editSubtitle, new LayoutParams(-2, -2));

        // 2. Scrollable body (clipped strictly below top bar so nothing bleeds over header)
        scroller = new QsScrollView(c);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        scroller.setFillViewport(false);
        scroller.setClipToPadding(true);
        scroller.setClipChildren(true);

        bodyContent = new LinearLayout(c);
        bodyContent.setOrientation(VERTICAL);
        bodyContent.setClipChildren(true);
        bodyContent.setClipToPadding(true);
        bodyContent.setPadding(0, 0, 0, Theme.dp(c, 28));
        bodyContent.addView(editTitleBlock, new LayoutParams(-1, -2));

        brightnessBar = new BrightnessBar(c);
        LayoutParams brightLp = new LayoutParams(-1, -2);
        brightLp.bottomMargin = Theme.dp(c, 14);
        bodyContent.addView(brightnessBar, brightLp);

        // Active tile grid wrapped in a rounded accent-outlined frame during Edit Mode
        gridFrame = new LinearLayout(c);
        gridFrame.setOrientation(VERTICAL);
        gridFrame.setClipChildren(false);
        gridContainer = new LinearLayout(c);
        gridContainer.setOrientation(VERTICAL);
        gridContainer.setClipChildren(false);
        gridFrame.addView(gridContainer, new LayoutParams(-1, -2));
        bodyContent.addView(gridFrame, new LayoutParams(-1, -2));

        // Edit-only Available Tiles frosted tray (matching 9to5Google A16 QPR1)
        availableCard = new LinearLayout(c);
        availableCard.setOrientation(VERTICAL);
        availableCard.setVisibility(View.GONE);
        availableCard.setPadding(Theme.dp(c, 14), Theme.dp(c, 14), Theme.dp(c, 14), Theme.dp(c, 10));
        LayoutParams avCardLp = new LayoutParams(-1, -2);
        avCardLp.topMargin = Theme.dp(c, 16);

        TextView avTitle = new TextView(c);
        avTitle.setText("Available tiles");
        avTitle.setTypeface(Theme.FONT_MEDIUM);
        avTitle.setTextSize(14f);
        avTitle.setTextColor(Theme.ON_SURFACE);
        avTitle.setPadding(Theme.dp(c, 4), 0, 0, Theme.dp(c, 12));
        availableCard.addView(avTitle, new LayoutParams(-1, -2));

        availableGrid = new LinearLayout(c);
        availableGrid.setOrientation(VERTICAL);
        availableCard.addView(availableGrid, new LayoutParams(-1, -2));
        bodyContent.addView(availableCard, avCardLp);

        mediaCard = new MediaCard(c);
        LayoutParams mediaLp = new LayoutParams(-1, -2);
        mediaLp.topMargin = Theme.dp(c, 14);
        bodyContent.addView(mediaCard, mediaLp);

        scroller.addView(bodyContent, new FrameLayout.LayoutParams(-1, -2));
        addView(scroller, new LayoutParams(-1, 0, 1f));

        // 3. Bottom handle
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
        // Keep transparent so One UI 9 live blur flows seamlessly with no seam under status bar
        backdrop = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { 0x00000000, 0x00000000 }
        );
        if (!samsungMode) setBackground(backdrop);
    }

    private void updateRemoveButton() {
        boolean hasSel = selectedSpec != null;
        removeBtn.setEnabled(hasSel);
        removeBtn.setAlpha(hasSel ? 1f : 0.45f);
        removeBtn.setTextColor(hasSel ? Theme.ON_ACCENT : Theme.ON_SURFACE_MUTED);
        removeBtn.setBackground(hasSel
            ? Theme.rippleRounded(ctx, Theme.ACCENT, Theme.RADIUS_CHIP, Theme.RIPPLE_DARK)
            : Theme.rippleGlass(ctx, Theme.SURFACE_ALT, Theme.RADIUS_CHIP, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));
    }

    private void applyLivePalette() {
        Theme.refreshDynamicPalette(ctx);
        rebuildBackdrop();
        clockView.setTextColor(Theme.ON_SURFACE);
        dateView.setTextColor(Theme.ON_SURFACE_MUTED);
        editTitle.setTextColor(Theme.ON_SURFACE);
        editSubtitle.setTextColor(Theme.ON_SURFACE_MUTED);
        resetChip.setTextColor(Theme.ON_SURFACE);
        resetChip.setBackground(Theme.rippleGlass(ctx, Theme.SURFACE_ALT, Theme.RADIUS_CHIP, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));
        updateRemoveButton();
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
        animate().cancel();
        animate()
            .translationY(-Theme.dpf(ctx, 72))
            .scaleX(0.97f)
            .scaleY(0.97f)
            .alpha(0f)
            .setDuration(185)
            .setInterpolator(new AccelerateInterpolator(1.35f))
            .withEndAction(new Runnable() {
                @Override
                public void run() {
                    setVisibility(View.GONE);
                    collapseShade();
                    setTranslationY(0f);
                    setScaleX(1f);
                    setScaleY(1f);
                    setAlpha(1f);
                    dismissing = false;
                }
            })
            .start();
    }

    void setShouldShow(boolean show) { shouldShow = show; }

    /** Passive feed of every touch the shade window sees, so the panel follows the finger even when Samsung's shade owns the gesture. */
    void onShadeTouch(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            endTracking();
            tracking = getVisibility() == View.VISIBLE && !editMode && !samsungMode && !dismissing;
            if (!tracking) return;
            downX = e.getRawX();
            downY = e.getRawY();
            startedOnControl = hits(brightnessBar, downX, downY) || hits(mediaCard, downX, downY);
            velocity = VelocityTracker.obtain();
            velocity.addMovement(e);
            return;
        }
        if (!tracking || velocity == null) return;
        velocity.addMovement(e);
        if (a == MotionEvent.ACTION_MOVE) {
            float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
            if (!following) {
                if (dy < -touchSlop && -dy > Math.abs(dx) * 1.2f && !scroller.canScrollVertically(1)) {
                    following = true; followVertical = true; followBase = dy;
                } else if (!startedOnControl && Math.abs(dx) > touchSlop * 2 && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    following = true; followVertical = false; followBase = dx;
                }
            }
            if (following) {
                animate().cancel();
                if (followVertical) {
                    float t = Math.min(0f, dy - followBase);
                    setTranslationY(t);
                    setAlpha(1f - Math.min(1f, -t / Math.max(1f, getHeight() * 0.45f)));
                } else {
                    float t = dx - followBase;
                    setTranslationX(t);
                    setAlpha(1f - Math.min(1f, Math.abs(t) / Math.max(1f, getWidth() * 0.6f)));
                }
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            finishFollow(a == MotionEvent.ACTION_UP);
        }
    }

    private static boolean hits(View v, float x, float y) {
        if (v.getVisibility() != View.VISIBLE) return false;
        int[] l = new int[2];
        v.getLocationOnScreen(l);
        return x >= l[0] && x <= l[0] + v.getWidth() && y >= l[1] && y <= l[1] + v.getHeight();
    }

    private void endTracking() {
        tracking = false;
        following = false;
        if (velocity != null) { velocity.recycle(); velocity = null; }
    }

    private void finishFollow(boolean up) {
        boolean was = following, vertical = followVertical;
        float vx = 0f, vy = 0f;
        if (velocity != null) {
            velocity.computeCurrentVelocity(1000);
            vx = velocity.getXVelocity();
            vy = velocity.getYVelocity();
        }
        endTracking();
        if (!was) return;
        float fling = ViewConfiguration.get(ctx).getScaledMinimumFlingVelocity() * 4f;
        boolean leave = up && (vertical
            ? (vy < -fling || getTranslationY() < -getHeight() * 0.25f)
            : (Math.abs(vx) > fling * 1.5f || Math.abs(getTranslationX()) > getWidth() * 0.3f));
        animate().cancel();
        if (!leave) {
            animate().translationX(0f).translationY(0f).alpha(1f)
                .setDuration(200).setInterpolator(new DecelerateInterpolator(1.6f)).start();
            return;
        }
        dismissing = true;
        long dur;
        ViewPropertyAnimator anim = animate().alpha(0f)
            .setInterpolator(new DecelerateInterpolator(1.3f));
        if (vertical) {
            float curY = getTranslationY();
            float speed = Math.abs(vy);
            float momentum = Math.max(Theme.dpf(ctx, 220), Math.min(getHeight() * 0.65f, speed * 0.24f));
            dur = (long) Math.max(150, Math.min(260, 260f - (speed / 4500f) * 110f));
            anim.translationY(curY - momentum).setDuration(dur);
        } else {
            float tx = getTranslationX();
            float dir = Math.abs(vx) > 200f ? Math.signum(vx) : (tx >= 0 ? 1f : -1f);
            float speed = Math.abs(vx);
            float momentumX = Math.max(Theme.dpf(ctx, 180), Math.min(getWidth() * 0.65f, speed * 0.22f));
            dur = (long) Math.max(150, Math.min(240, 240f - (speed / 4500f) * 90f));
            anim.translationX(tx + dir * momentumX).setDuration(dur);
        }
        anim.withEndAction(new Runnable() {
            @Override
            public void run() { finishHidden(); }
        }).start();
        if (vertical) collapseShade();
        // If Samsung's shade did not follow us out, bring the panel back
        removeCallbacks(restoreCheck);
        postDelayed(restoreCheck, 700);
    }

    private void finishHidden() {
        setVisibility(View.GONE);
        setTranslationX(0f);
        setTranslationY(0f);
        setScaleX(1f);
        setScaleY(1f);
        setAlpha(1f);
        dismissing = false;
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

    private void detach(View v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }

    private void setEditMode(boolean enable) {
        if (editMode == enable) return;
        editMode = enable;
        draggingSpec = null;
        selectedSpec = null;
        poolRetries = 0;

        headerRow.setVisibility(enable ? View.GONE : View.VISIBLE);
        editTopBar.setVisibility(enable ? View.VISIBLE : View.GONE);
        editTopBar.setElevation(0f);
        detach(editTitleBlock);
        detach(gridContainer);
        detach(availableCard);
        LayoutParams cardLp = new LayoutParams(-1, -2);
        cardLp.topMargin = Theme.dp(ctx, 16);

        if (enable) {
            // A fresh page every time, so nothing stale can overlap the toolbar
            int pad = Theme.dp(ctx, 10);
            GradientDrawable frameBg = Theme.glassRounded(
                ctx, (Theme.SURFACE & 0x00FFFFFF) | 0x52000000, 28, Theme.ACCENT);
            frameBg.setStroke(Math.max(2, Theme.dp(ctx, 1.6f)), Theme.ACCENT);
            LinearLayout frame = new LinearLayout(ctx);
            frame.setOrientation(VERTICAL);
            frame.setBackground(frameBg);
            frame.setPadding(pad, pad, pad, pad);
            frame.addView(gridContainer, new LayoutParams(-1, -2));

            availableCard.setBackground(Theme.glassRounded(ctx, Theme.SURFACE, 28, Theme.GLASS_BORDER));
            availableCard.setVisibility(View.VISIBLE);
            editTitleBlock.setVisibility(View.VISIBLE);

            LinearLayout body = new LinearLayout(ctx);
            body.setOrientation(VERTICAL);
            body.setPadding(0, 0, 0, Theme.dp(ctx, 28));
            body.addView(editTitleBlock, new LayoutParams(-1, -2));
            body.addView(frame, new LayoutParams(-1, -2));
            body.addView(availableCard, cardLp);

            editScroller = new QsScrollView(ctx);
            editScroller.setVerticalScrollBarEnabled(false);
            editScroller.addView(body, new FrameLayout.LayoutParams(-1, -2));
            scroller.setVisibility(View.GONE);
            addView(editScroller, indexOfChild(scroller) + 1, new LayoutParams(-1, 0, 1f));

            updateRemoveButton();
            rebuildAll(false);
            renderAvailablePool();
        } else {
            if (editScroller != null) {
                editScroller.removeAllViews();
                removeView(editScroller);
                editScroller = null;
            }
            editTitleBlock.setVisibility(View.GONE);
            availableCard.setVisibility(View.GONE);
            bodyContent.addView(editTitleBlock, 0, new LayoutParams(-1, -2));
            gridFrame.addView(gridContainer, new LayoutParams(-1, -2));
            bodyContent.addView(availableCard, bodyContent.indexOfChild(gridFrame) + 1, cardLp);
            scroller.setVisibility(View.VISIBLE);
            scroller.scrollTo(0, 0);
            rebuildAll(false);
            mediaCard.refreshSessions();
        }
    }

    void onPanelActivated() {
        brightnessBar.startObserving();
        mediaCard.startListening();
    }

    void onPanelDeactivated() {
        endTracking();
        brightnessBar.stopObserving();
        mediaCard.stopListening();
    }

    void forceHideInstant() {
        if (editMode) setEditMode(false);
        endTracking();
        setTranslationX(0f);
        dismissing = false;
        animate().cancel();
        setVisibility(View.GONE);
        setAlpha(1f);
        setTranslationY(0f);
        setScaleX(1f);
        setScaleY(1f);
    }

    void onPanelVisibilityChanged(boolean visible) {
        if (visible && !samsungMode) {
            dismissing = false;
            applyLivePalette();
            mediaCard.refreshSessions();
            animateOpen();
        } else if (!visible) {
            if (editMode) setEditMode(false);
            if (dismissing || getVisibility() != View.VISIBLE) return;
            dismissing = true;
            animate().cancel();
            float curY = getTranslationY();
            float targetY = curY - Theme.dpf(ctx, 220);
            animate()
                .translationY(targetY)
                .scaleX(0.98f)
                .scaleY(0.98f)
                .alpha(0f)
                .setDuration(210)
                .setInterpolator(new DecelerateInterpolator(1.35f))
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        setVisibility(View.GONE);
                        setTranslationY(0f);
                        setScaleX(1f);
                        setScaleY(1f);
                        setAlpha(1f);
                        dismissing = false;
                    }
                })
                .start();
        }
    }

    private void animateOpen() {
        animate().cancel();
        setTranslationX(0f);
        setAlpha(0f);
        setTranslationY(-Theme.dpf(ctx, 18));
        setScaleX(0.985f);
        setScaleY(0.985f);
        setVisibility(View.VISIBLE);
        animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220)
            .setInterpolator(new OvershootInterpolator(1.1f))
            .start();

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
        selectedSpec = null;
        initDefaultLayout();
        saveLayout();
        updateRemoveButton();
        rebuildAll(false);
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

    private void removeSpec(String spec) {
        for (int i = 0; i < activeLayout.size(); i++) {
            if (activeLayout.get(i).spec.equals(spec)) {
                activeLayout.remove(i);
                break;
            }
        }
        if (spec.equals(selectedSpec)) selectedSpec = null;
        saveLayout();
        updateRemoveButton();
        rebuildAll(false);
        renderAvailablePool();
    }

    // --- TileView.EditCallbacks ---
    @Override
    public void onSelect(String spec) {
        selectedSpec = spec.equals(selectedSpec) ? null : spec;
        updateRemoveButton();
        for (TileView tv : tileViews.values()) {
            tv.setEditState(editMode, tv.getSpec().equals(selectedSpec));
        }
    }

    @Override
    public void onToggleSize(String spec) {
        for (LayoutItem it : activeLayout) {
            if (it.spec.equals(spec)) {
                it.compact = !it.compact;
                break;
            }
        }
        selectedSpec = spec;
        saveLayout();
        updateRemoveButton();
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
            tv.setEditState(editMode, item.spec.equals(selectedSpec));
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
        // Keep only tiles that really exist, have a label, and are not a duplicate of one already in the panel
        poolPending = false;
        Set<String> seenLabels = new HashSet<String>();
        for (LayoutItem it : activeLayout) seenLabels.add(labelOf(latestTiles.get(it.spec)).toLowerCase(Locale.ROOT));
        List<String> out = new ArrayList<String>();
        for (String spec : candidates) {
            if (badSpecs.contains(spec)) continue;
            Object tile = tryCreateTile(spec);
            if (tile == null) { badSpecs.add(spec); continue; }
            String label = labelOf(tile);
            if (label.length() == 0) { poolPending = true; continue; }
            if (seenLabels.add(label.toLowerCase(Locale.ROOT))) out.add(spec);
        }
        return out;
    }

    private String labelOf(Object tile) {
        if (tile == null) return "";
        try {
            Object l = safeField(XposedHelpers.callMethod(tile, "getState"), "label");
            return l == null ? "" : l.toString().trim();
        } catch (Throwable t) {
            return "";
        }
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

    /**
     * Renders the 4-column circular "+" available tiles tray matching Android 16 QPR1!
     */
    private void renderAvailablePool() {
        availableGrid.removeAllViews();
        List<String> pool = discoverAvailableSpecs();
        if (poolPending && editMode && poolRetries++ < 4) {
            poolPending = false;
            postDelayed(new Runnable() {
                @Override
                public void run() { if (editMode) renderAvailablePool(); }
            }, 700);
        }

        if (pool.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("All available tiles are in your panel.");
            empty.setTextSize(12.5f);
            empty.setTextColor(Theme.ON_SURFACE_MUTED);
            availableGrid.addView(empty);
            return;
        }

        LinearLayout row = null;
        for (int i = 0; i < pool.size(); i++) {
            if (i % 4 == 0) {
                row = newRow();
                LayoutParams rlp = new LayoutParams(-1, -2);
                rlp.bottomMargin = Theme.dp(ctx, 12);
                availableGrid.addView(row, rlp);
            }
            final String spec = pool.get(i);
            Object tile = latestTiles.get(spec);
            View item = createAvailableCircleTile(spec, tile);
            row.addView(item, new LayoutParams(0, -2, 1f));
        }
        int rem = pool.size() % 4;
        if (rem != 0 && row != null) {
            for (int k = 0; k < 4 - rem; k++) {
                row.addView(new View(ctx), new LayoutParams(0, 1, 1f));
            }
        }
    }

    private View createAvailableCircleTile(final String spec, Object tile) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Theme.dp(ctx, 2), 0, Theme.dp(ctx, 2), 0);

        FrameLayout circleWrap = new FrameLayout(ctx);
        int circleSize = Theme.dp(ctx, 56);
        FrameLayout circle = new FrameLayout(ctx);
        circle.setBackground(Theme.rippleGlass(ctx, Theme.SURFACE_ALT, 28, Theme.GLASS_BORDER, Theme.RIPPLE_LIGHT));

        CharSequence label = prettifySpec(spec);
        boolean iconAdded = false;
        int iconSize = Theme.dp(ctx, 22);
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
                        Bitmap bmp = Bitmap.createBitmap(iconSize, iconSize, Bitmap.Config.ARGB_8888);
                        Rect old = d.copyBounds();
                        d.setBounds(0, 0, iconSize, iconSize);
                        d.draw(new Canvas(bmp));
                        d.setBounds(old);
                        ImageView iv = new ImageView(ctx);
                        iv.setImageBitmap(bmp);
                        iv.setColorFilter(Theme.ON_SURFACE, PorterDuff.Mode.SRC_IN);
                        circle.addView(iv, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
                        iconAdded = true;
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (!iconAdded) {
            ImageView iv = new ImageView(ctx);
            iv.setImageDrawable(Icons.makeForSpec(ctx, spec, Theme.ON_SURFACE, 22));
            circle.addView(iv, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        }

        circleWrap.addView(circle, new FrameLayout.LayoutParams(circleSize, circleSize, Gravity.CENTER));

        // Top-right "+" pill badge (matching Data Saver in 9to5Google A16 QPR1 screenshot!)
        FrameLayout plusBadge = new FrameLayout(ctx);
        plusBadge.setBackground(Theme.rounded(ctx, Theme.ACCENT, 11));
        ImageView plusIv = new ImageView(ctx);
        plusIv.setImageDrawable(Icons.make(ctx, Icons.PLUS, Theme.ON_ACCENT, 12));
        plusBadge.addView(plusIv, new FrameLayout.LayoutParams(Theme.dp(ctx, 12), Theme.dp(ctx, 12), Gravity.CENTER));
        FrameLayout.LayoutParams pbLp = new FrameLayout.LayoutParams(
            Theme.dp(ctx, 20), Theme.dp(ctx, 20), Gravity.TOP | Gravity.END);
        pbLp.rightMargin = Theme.dp(ctx, 4);
        circleWrap.addView(plusBadge, pbLp);

        col.addView(circleWrap, new LayoutParams(circleSize + Theme.dp(ctx, 12), circleSize + Theme.dp(ctx, 4)));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTypeface(Theme.FONT_REGULAR);
        tv.setTextSize(11f);
        tv.setTextColor(Theme.ON_SURFACE_MUTED);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams tvLp = new LayoutParams(-1, -2);
        tvLp.topMargin = Theme.dp(ctx, 4);
        col.addView(tv, tvLp);

        Theme.attachPressScale(col, 0.91f);
        col.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                Object created = tryCreateTile(spec);
                if (created != null) {
                    activeLayout.add(new LayoutItem(spec, true));
                    selectedSpec = spec;
                    saveLayout();
                    updateRemoveButton();
                    rebuildAll(false);
                    renderAvailablePool();
                } else {
                    v.animate().alpha(0.35f).setDuration(150).start();
                }
            }
        });
        return col;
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
     * Overflow-aware ScrollView:
     * Only locks Samsung's shade parent when content actually overflows AND can scroll
     * in the direction of the drag; otherwise cleanly slides out on upward swipe.
     */
    private final class QsScrollView extends ScrollView {
        QsScrollView(Context c) {
            super(c);
        }

        private boolean hasOverflow() {
            return getChildCount() > 0 && getChildAt(0).getHeight() > getHeight();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (draggingSpec != null) return super.dispatchTouchEvent(ev);
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dismissStartY = ev.getRawY();
                dismissStartX = ev.getRawX();
                // Claim the gesture up front only if there is something to scroll
                Theme.lockAncestors(this, hasOverflow());
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dy = ev.getRawY() - dismissStartY;
                float dx = ev.getRawX() - dismissStartX;
                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                    // Sideways swipe: hand it back to the shade so it can switch panels
                    Theme.lockAncestors(this, false);
                } else if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                    // Swiping up past the end of the list closes the panel, so don't lock it in
                    Theme.lockAncestors(this, dy < 0 ? canScrollVertically(1) : canScrollVertically(-1));
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                Theme.lockAncestors(this, false);
            }
            return super.dispatchTouchEvent(ev);
        }
    }
}
