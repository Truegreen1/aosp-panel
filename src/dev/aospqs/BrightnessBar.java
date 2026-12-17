package dev.aospqs;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
 * Material 3 Expressive (Android 16 QPR1) segmented brightness slider.
 * Renders the rounded active track, crisp vertical pill handle extending past the bar,
 * rounded dark unfilled track, and holds/drags smoothly by locking all ancestor ViewParents
 * and cooling down ContentObserver updates after release.
 */
final class BrightnessBar extends LinearLayout {
    private static final int MIN_BRIGHTNESS = 2;
    private static final int MAX_BRIGHTNESS = 255;

    private final ExpressiveSlider slider;
    private final FrameLayout autoBtn;
    private final Icons.VectorIcon autoIcon;
    private final ContentResolver resolver;
    private boolean dragging = false;
    private long lastUserWriteMs = 0L;
    private boolean observing = false;

    private final ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange, Uri uri) {
            // Ignore our own write echoes for 350ms so the thumb never snaps backward
            if (!dragging && SystemClock.uptimeMillis() - lastUserWriteMs > 350L) {
                syncFromSystem();
            }
        }
    };

    BrightnessBar(final Context c) {
        super(c);
        this.resolver = c.getContentResolver();
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);

        int barHeight = Theme.dp(c, 50);

        slider = new ExpressiveSlider(c);
        LayoutParams sliderLp = new LayoutParams(0, barHeight, 1f);
        sliderLp.rightMargin = Theme.dp(c, 8);
        addView(slider, sliderLp);

        // Compact Auto-brightness toggle button
        autoBtn = new FrameLayout(c);
        autoIcon = new Icons.VectorIcon(Icons.AUTO_BRIGHT, Theme.ON_SURFACE, Theme.dp(c, 20));
        ImageView autoIv = new ImageView(c);
        autoIv.setImageDrawable(autoIcon);
        autoBtn.addView(autoIv, new FrameLayout.LayoutParams(
            Theme.dp(c, 20), Theme.dp(c, 20), Gravity.CENTER));
        Theme.attachPressScale(autoBtn, 0.90f);
        autoBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                toggleAutoBrightness();
            }
        });
        int btnSize = Theme.dp(c, 42);
        addView(autoBtn, new LayoutParams(btnSize, btnSize));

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
        if (dragging) return;
        int val = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128);
        val = Math.max(MIN_BRIGHTNESS, Math.min(MAX_BRIGHTNESS, val));
        slider.setFraction((float) val / (float) MAX_BRIGHTNESS);

        int mode = Settings.System.getInt(
            resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        boolean isAuto = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
        autoBtn.setBackground(Theme.rippleRounded(
            getContext(),
            isAuto ? Theme.ACCENT : Theme.SURFACE,
            isAuto ? 14 : 21,
            isAuto ? Theme.RIPPLE_DARK : Theme.RIPPLE_LIGHT
        ));
        autoIcon.setIconColor(isAuto ? Theme.ON_ACCENT : Theme.ON_SURFACE);
    }

    private void writeBrightness(float fraction) {
        lastUserWriteMs = SystemClock.uptimeMillis();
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
     * Exact A16 QPR1 Expressive slider geometry:
     * [ rounded active bar ]  |  [ rounded dark track ]
     * Locks every ancestor ViewParent while held so dragging is silky smooth.
     */
    private final class ExpressiveSlider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float fraction = 0.5f;
        private int lastBucket = -1;

        ExpressiveSlider(Context c) {
            super(c);
            setClickable(true);
        }

        void setFraction(float f) {
            float clamped = Math.max(0.02f, Math.min(1f, f));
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

            Context c = getContext();
            float trackH = Theme.dpf(c, 36);
            float trackTop = (h - trackH) * 0.5f;
            float trackBottom = trackTop + trackH;
            float outerR = Theme.dpf(c, 12);
            float innerR = Theme.dpf(c, 3.5f);

            float handleW = Theme.dpf(c, dragging ? 5.5f : 4f);
            float handleH = Theme.dpf(c, dragging ? 50 : 46);
            float handleTop = (h - handleH) * 0.5f;
            float gap = Theme.dpf(c, 5.5f);

            float minX = Theme.dpf(c, 22);
            float maxX = w - Theme.dpf(c, 10);
            float handleX = minX + (maxX - minX) * fraction;

            paint.setStyle(Paint.Style.FILL);

            // Left active rounded track
            float leftEnd = handleX - handleW * 0.5f - gap;
            if (leftEnd > outerR * 0.5f) {
                paint.setColor(Theme.ACCENT_TRACK);
                RectF activeRect = new RectF(0, trackTop, leftEnd, trackBottom);
                canvas.drawRoundRect(activeRect, outerR, outerR, paint);
                // Square off inner edge slightly like Expressive segments
                if (leftEnd > outerR + innerR) {
                    canvas.drawRoundRect(
                        new RectF(leftEnd - outerR, trackTop, leftEnd, trackBottom),
                        innerR, innerR, paint
                    );
                }
            }

            // Right inactive rounded track
            float rightStart = handleX + handleW * 0.5f + gap;
            if (rightStart < w - outerR * 0.5f) {
                paint.setColor(Theme.SURFACE);
                RectF inactiveRect = new RectF(rightStart, trackTop, w, trackBottom);
                canvas.drawRoundRect(inactiveRect, outerR, outerR, paint);
                if (w - rightStart > outerR + innerR) {
                    canvas.drawRoundRect(
                        new RectF(rightStart, trackTop, rightStart + outerR, trackBottom),
                        innerR, innerR, paint
                    );
                }
            }

            // Vertical Expressive handle pill
            paint.setColor(Theme.ACCENT_TRACK);
            canvas.drawRoundRect(
                new RectF(handleX - handleW * 0.5f, handleTop, handleX + handleW * 0.5f, handleTop + handleH),
                handleW * 0.5f, handleW * 0.5f, paint
            );

            // Sun icon inside the left end of the active bar
            float iconSize = Theme.dpf(c, 18);
            float cx = Theme.dpf(c, 18);
            float cy = h * 0.5f;
            int iconColor = leftEnd > cx + iconSize * 0.3f ? Theme.ON_ACCENT : Theme.ON_SURFACE;
            drawSun(canvas, cx, cy, iconSize, iconColor);
        }

        private void drawSun(Canvas canvas, float cx, float cy, float s, int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, s * 0.21f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(s * 0.088f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                float r1 = s * 0.30f;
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
        public boolean dispatchTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                Theme.lockAncestors(this, true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                Theme.lockAncestors(this, false);
            }
            return super.dispatchTouchEvent(e);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dragging = true;
                Theme.lockAncestors(this, true);
                updateFromX(e.getX(), true);
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                dragging = true;
                Theme.lockAncestors(this, true);
                updateFromX(e.getX(), false);
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                Theme.lockAncestors(this, false);
                invalidate();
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
            float minX = Theme.dpf(getContext(), 22);
            float maxX = w - Theme.dpf(getContext(), 10);
            float f = Math.max(0.01f, Math.min(1f, (x - minX) / Math.max(1f, maxX - minX)));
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
