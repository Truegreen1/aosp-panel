package dev.aospqs;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import de.robv.android.xposed.XposedBridge;

/**
 * Pixel-style thick brightness slider with overlapping-tint sun icon,
 * auto-brightness toggle pill, and ContentObserver sync.
 */
final class BrightnessBar extends LinearLayout {
    private static final int MIN_BRIGHTNESS = 2;
    private static final int MAX_BRIGHTNESS = 255;

    private final SeekBar seekBar;
    private final Icons.VectorIcon sunIcon;
    private final FrameLayout autoBtn;
    private final Icons.VectorIcon autoIcon;
    private final GradientDrawable autoBg;
    private final ContentResolver resolver;
    private boolean dragging = false;
    private boolean observing = false;

    private final ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange, Uri uri) {
            if (!dragging) syncFromSystem();
        }
    };

    BrightnessBar(final Context c) {
        super(c);
        this.resolver = c.getContentResolver();
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);

        int barHeight = Theme.dp(c, 48);

        // Slider container (FrameLayout holds SeekBar + overlaid sun icon)
        FrameLayout sliderWrap = new FrameLayout(c);
        seekBar = new SeekBar(c);
        seekBar.setMax(MAX_BRIGHTNESS);
        seekBar.setPadding(0, 0, 0, 0);
        seekBar.setThumb(null);

        GradientDrawable trackBg = Theme.rounded(c, Theme.SURFACE, Theme.RADIUS_PILL);
        GradientDrawable fill = Theme.rounded(c, Theme.ACCENT, Theme.RADIUS_PILL);
        LayerDrawable track = new LayerDrawable(new Drawable[] {
            trackBg,
            new ClipDrawable(fill, Gravity.LEFT, ClipDrawable.HORIZONTAL)
        });
        track.setId(0, android.R.id.background);
        track.setId(1, android.R.id.progress);
        seekBar.setProgressDrawable(track);

        sliderWrap.addView(seekBar, new FrameLayout.LayoutParams(-1, barHeight));

        sunIcon = new Icons.VectorIcon(Icons.SUN, Theme.ON_SURFACE, Theme.dp(c, 22));
        ImageView sunView = new ImageView(c);
        sunView.setImageDrawable(sunIcon);
        FrameLayout.LayoutParams sunLp = new FrameLayout.LayoutParams(
            Theme.dp(c, 22), Theme.dp(c, 22), Gravity.CENTER_VERTICAL | Gravity.START);
        sunLp.leftMargin = Theme.dp(c, 15);
        sliderWrap.addView(sunView, sunLp);

        LayoutParams wrapLp = new LayoutParams(0, barHeight, 1f);
        wrapLp.rightMargin = Theme.dp(c, 8);
        addView(sliderWrap, wrapLp);

        // Auto-brightness pill toggle button
        autoBtn = new FrameLayout(c);
        autoBg = Theme.rounded(c, Theme.SURFACE, Theme.RADIUS_PILL);
        autoBtn.setBackground(Theme.rippleRounded(c, Theme.SURFACE, Theme.RADIUS_PILL, Theme.RIPPLE_LIGHT));
        autoIcon = new Icons.VectorIcon(Icons.AUTO_BRIGHT, Theme.ON_SURFACE, Theme.dp(c, 22));
        ImageView autoIv = new ImageView(c);
        autoIv.setImageDrawable(autoIcon);
        autoBtn.addView(autoIv, new FrameLayout.LayoutParams(
            Theme.dp(c, 22), Theme.dp(c, 22), Gravity.CENTER));
        Theme.attachPressScale(autoBtn, 0.92f);
        autoBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleAutoBrightness();
            }
        });
        addView(autoBtn, new LayoutParams(barHeight, barHeight));

        // Prevent ScrollView from stealing horizontal drag gestures
        seekBar.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            }
        });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                updateSunTint(value);
                if (fromUser) {
                    int clamped = Math.max(MIN_BRIGHTNESS, value);
                    try {
                        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, clamped);
                    } catch (Throwable t) {
                        XposedBridge.log("AOSPQS brightness write failed: " + t);
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
            }
        });

        syncFromSystem();
    }

    void startObserving() {
        if (observing) return;
        try {
            resolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, observer);
            resolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE), false, observer);
            observing = true;
            syncFromSystem();
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS brightness observer failed: " + t);
        }
    }

    void stopObserving() {
        if (!observing) return;
        try {
            resolver.unregisterContentObserver(observer);
        } catch (Throwable ignored) {}
        observing = false;
    }

    void syncFromSystem() {
        int val = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128);
        val = Math.max(0, Math.min(MAX_BRIGHTNESS, val));
        seekBar.setProgress(val);
        updateSunTint(val);

        int mode = Settings.System.getInt(
            resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        boolean isAuto = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
        autoBg.setColor(isAuto ? Theme.ACCENT : Theme.SURFACE);
        autoBtn.setBackground(Theme.rippleRounded(
            getContext(),
            isAuto ? Theme.ACCENT : Theme.SURFACE,
            Theme.RADIUS_PILL,
            isAuto ? Theme.RIPPLE_DARK : Theme.RIPPLE_LIGHT
        ));
        autoIcon.setIconColor(isAuto ? Theme.ON_ACCENT : Theme.ON_SURFACE);
    }

    private void toggleAutoBrightness() {
        try {
            int mode = Settings.System.getInt(
                resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            int next = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                ? Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                : Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, next);
            syncFromSystem();
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS auto-brightness toggle failed: " + t);
        }
    }

    private void updateSunTint(int value) {
        // Flip icon to dark blue once the bright accent bar passes behind it
        sunIcon.setIconColor(value >= 38 ? Theme.ON_ACCENT : Theme.ON_SURFACE);
    }
}
