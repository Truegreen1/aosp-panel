package dev.aospqs;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import de.robv.android.xposed.XposedBridge;

/**
 * Custom Canvas-drawn Pixel OS brightness pill slider.
 * Renders the full 52dp pill height (avoiding Android SeekBar's maxHeight squash bug),
 * smoothly clips a dual-tone sun icon right at the fill boundary, and pairs with an
 * auto-brightness toggle button and live ContentObserver sync.
 */
final class BrightnessBar extends LinearLayout {
    private static final int MIN_BRIGHTNESS = 2;
    private static final int MAX_BRIGHTNESS = 255;

    private final PillSlider slider;
    private final FrameLayout autoBtn;
    private final Icons.VectorIcon autoIcon;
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

        int barHeight = Theme.dp(c, 52);

        slider = new PillSlider(c);
        LayoutParams sliderLp = new LayoutParams(0, barHeight, 1f);
        sliderLp.rightMargin = Theme.dp(c, 8);
        addView(slider, sliderLp);

        // Auto-brightness circular pill button
        autoBtn = new FrameLayout(c);
        autoIcon = new Icons.VectorIcon(Icons.AUTO_BRIGHT, Theme.ON_SURFACE, Theme.dp(c, 22));
        ImageView autoIv = new ImageView(c);
        autoIv.setImageDrawable(autoIcon);
        autoBtn.addView(autoIv, new FrameLayout.LayoutParams(
            Theme.dp(c, 22), Theme.dp(c, 22), Gravity.CENTER));
        Theme.attachPressScale(autoBtn, 0.90f);
        autoBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                toggleAutoBrightness();
            }
        });
        addView(autoBtn, new LayoutParams(barHeight, barHeight));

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
        val = Math.max(MIN_BRIGHTNESS, Math.min(MAX_BRIGHTNESS, val));
        slider.setFraction((float) val / (float) MAX_BRIGHTNESS);

        int mode = Settings.System.getInt(
            resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        boolean isAuto = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
        autoBtn.setBackground(Theme.rippleRounded(
            getContext(),
            isAuto ? Theme.ACCENT : Theme.SURFACE,
            Theme.RADIUS_PILL,
            isAuto ? Theme.RIPPLE_DARK : Theme.RIPPLE_LIGHT
        ));
        autoIcon.setIconColor(isAuto ? Theme.ON_ACCENT : Theme.ON_SURFACE);
    }

    private void writeBrightness(float fraction) {
        int val = Math.round(fraction * MAX_BRIGHTNESS);
        val = Math.max(MIN_BRIGHTNESS, Math.min(MAX_BRIGHTNESS, val));
        try {
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, val);
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS brightness write failed: " + t);
        }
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

    /**
     * Full-height Canvas pill slider with rounded clip mask and dual-tone sun icon.
     */
    private final class PillSlider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();
        private final RectF rect = new RectF();
        private float fraction = 0.5f;
        private int lastBucket = -1;

        PillSlider(Context c) {
            super(c);
        }

        void setFraction(float f) {
            float clamped = Math.max(0f, Math.min(1f, f));
            if (Math.abs(clamped - fraction) > 0.001f) {
                fraction = clamped;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float r = h * 0.5f;
            rect.set(0, 0, w, h);

            // Clip entire slider to exact capsule shape
            clipPath.reset();
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clipPath);

            // Unfilled track
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Theme.SURFACE);
            canvas.drawRect(rect, paint);

            // Active rounded fill (always keeps at least one circle width visible like Pixel OS)
            float fillEnd = Math.max(h, fraction * w);
            paint.setColor(Theme.ACCENT);
            canvas.drawRoundRect(new RectF(0, 0, fillEnd, h), r, r, paint);

            // Crisp sun icon at the left end — dark on the filled side, light on the unfilled side
            float cx = r;
            float cy = r;
            float iconSize = h * 0.44f;

            // Draw white sun across whole icon area clipped to unfilled region
            canvas.save();
            canvas.clipRect(fillEnd, 0, w, h);
            drawSun(canvas, cx, cy, iconSize, Theme.ON_SURFACE);
            canvas.restore();

            // Draw dark blue sun clipped to filled region
            canvas.save();
            canvas.clipRect(0, 0, fillEnd, h);
            drawSun(canvas, cx, cy, iconSize, Theme.ON_ACCENT);
            canvas.restore();

            canvas.restore();
        }

        private void drawSun(Canvas canvas, float cx, float cy, float s, int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, s * 0.22f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(s * 0.085f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                float r1 = s * 0.31f;
                float r2 = s * 0.43f;
                canvas.drawLine(
                    cx + (float) Math.cos(a) * r1,
                    cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2,
                    cy + (float) Math.sin(a) * r2,
                    paint
                );
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                updateFromX(e.getX(), true);
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                updateFromX(e.getX(), false);
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                performClick();
                return true;
            }
            return super.onTouchEvent(e);
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }

        private void updateFromX(float x, boolean force) {
            float w = getWidth();
            if (w <= 0) return;
            float f = Math.max(0.01f, Math.min(1f, x / w));
            if (force || Math.abs(f - fraction) > 0.002f) {
                fraction = f;
                invalidate();
                writeBrightness(f);
                int bucket = Math.round(f * 20f);
                if (bucket != lastBucket) {
                    lastBucket = bucket;
                    if (bucket == 0 || bucket == 20) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                }
            }
        }
    }
}
