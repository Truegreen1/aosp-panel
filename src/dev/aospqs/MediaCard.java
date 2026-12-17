package dev.aospqs;

import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.util.List;

/**
 * Pixel OS Media Player card powered by MediaSessionManager.
 * Features dynamic accent tint sampled from album art, custom-drawn sleek
 * progress bar with a vertical pill handle, and smooth transport controls.
 */
final class MediaCard extends FrameLayout {
    private final Context ctx;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final ImageView artView;
    private final Icons.VectorIcon noteIcon;
    private final TextView appChip;
    private final TextView titleView;
    private final TextView artistView;
    private final FrameLayout playPauseBtn;
    private final ImageView playPauseIv;
    private final SlimProgressBar progressBar;
    private final TextView elapsedView;
    private final TextView durationView;

    private MediaSessionManager sessionManager;
    private MediaController activeController;
    private boolean registered = false;
    private boolean scrubbing = false;
    private long trackDurationMs = 0L;
    private int lastArtId = 0;
    private int accentColor = Theme.ACCENT;
    private int onAccentColor = Theme.ON_ACCENT;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            updateProgressOnly();
            if (isPlaying() && getVisibility() == View.VISIBLE && registered) {
                handler.postDelayed(this, 500L);
            }
        }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
        new MediaSessionManager.OnActiveSessionsChangedListener() {
            @Override
            public void onActiveSessionsChanged(List<MediaController> controllers) {
                pickController(controllers);
            }
        };

    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            renderState();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            renderState();
        }

        @Override
        public void onSessionDestroyed() {
            refreshSessions();
        }
    };

    MediaCard(final Context c) {
        super(c);
        this.ctx = c;
        setVisibility(View.GONE);
        setBackground(Theme.rounded(c, Theme.SURFACE, Theme.RADIUS_CARD));

        final float radiusPx = Theme.dpf(c, Theme.RADIUS_CARD);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        setClipToOutline(true);

        // Background album art
        artView = new ImageView(c);
        artView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artView.setAlpha(0.72f);
        addView(artView, new LayoutParams(-1, -1));

        // Subtle readability scrim gradient over album art
        View scrim = new View(c);
        GradientDrawable scrimGrad = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { 0x55101216, 0xA8101216, 0xDD101216 }
        );
        scrim.setBackground(scrimGrad);
        addView(scrim, new LayoutParams(-1, -1));

        // Foreground content
        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Theme.dp(c, 16), Theme.dp(c, 13), Theme.dp(c, 14), Theme.dp(c, 11));
        addView(content, new LayoutParams(-1, -2));

        // Top row: music note + app name
        LinearLayout topRow = new LinearLayout(c);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        noteIcon = new Icons.VectorIcon(Icons.MUSIC_NOTE, accentColor, Theme.dp(c, 15));
        ImageView noteIv = new ImageView(c);
        noteIv.setImageDrawable(noteIcon);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(Theme.dp(c, 15), Theme.dp(c, 15));
        noteLp.rightMargin = Theme.dp(c, 6);
        topRow.addView(noteIv, noteLp);

        appChip = new TextView(c);
        appChip.setTypeface(Theme.FONT_MEDIUM);
        appChip.setTextSize(11.5f);
        appChip.setTextColor(0xE6FFFFFF);
        appChip.setSingleLine(true);
        topRow.addView(appChip, new LinearLayout.LayoutParams(0, -2, 1f));

        content.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        // Middle row: track metadata + transport controls
        LinearLayout midRow = new LinearLayout(c);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        midRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(-1, -2);
        midLp.topMargin = Theme.dp(c, 10);
        midLp.bottomMargin = Theme.dp(c, 8);

        LinearLayout textCol = new LinearLayout(c);
        textCol.setOrientation(LinearLayout.VERTICAL);

        titleView = new TextView(c);
        titleView.setTypeface(Theme.FONT_MEDIUM);
        titleView.setTextSize(16f);
        titleView.setTextColor(0xFFFFFFFF);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView, new LinearLayout.LayoutParams(-1, -2));

        artistView = new TextView(c);
        artistView.setTypeface(Theme.FONT_REGULAR);
        artistView.setTextSize(13f);
        artistView.setTextColor(0xCCFFFFFF);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(artistView, new LinearLayout.LayoutParams(-1, -2));

        midRow.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        // Transport controls
        LinearLayout controls = new LinearLayout(c);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout prevBtn = iconButton(c, Icons.PREV, 0xF0FFFFFF, 34);
        prevBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (activeController != null) {
                    activeController.getTransportControls().skipToPrevious();
                }
            }
        });
        controls.addView(prevBtn, new LinearLayout.LayoutParams(Theme.dp(c, 34), Theme.dp(c, 34)));

        playPauseBtn = new FrameLayout(c);
        playPauseIv = new ImageView(c);
        playPauseIv.setImageDrawable(Icons.make(c, Icons.PLAY, onAccentColor, 20));
        playPauseBtn.addView(playPauseIv, new LayoutParams(Theme.dp(c, 20), Theme.dp(c, 20), Gravity.CENTER));
        Theme.attachPressScale(playPauseBtn, 0.88f);
        playPauseBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                togglePlayback();
            }
        });
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(Theme.dp(c, 46), Theme.dp(c, 44));
        ppLp.leftMargin = Theme.dp(c, 4);
        ppLp.rightMargin = Theme.dp(c, 4);
        controls.addView(playPauseBtn, ppLp);

        FrameLayout nextBtn = iconButton(c, Icons.NEXT, 0xF0FFFFFF, 34);
        nextBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (activeController != null) {
                    activeController.getTransportControls().skipToNext();
                }
            }
        });
        controls.addView(nextBtn, new LinearLayout.LayoutParams(Theme.dp(c, 34), Theme.dp(c, 34)));

        midRow.addView(controls, new LinearLayout.LayoutParams(-2, -2));
        content.addView(midRow, midLp);

        // Bottom row: elapsed + sleek custom Pixel progress bar + duration
        LinearLayout barRow = new LinearLayout(c);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setGravity(Gravity.CENTER_VERTICAL);

        elapsedView = timeLabel(c);
        durationView = timeLabel(c);
        durationView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        progressBar = new SlimProgressBar(c);

        barRow.addView(elapsedView, new LinearLayout.LayoutParams(Theme.dp(c, 34), -2));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(0, Theme.dp(c, 24), 1f);
        pbLp.leftMargin = Theme.dp(c, 6);
        pbLp.rightMargin = Theme.dp(c, 6);
        barRow.addView(progressBar, pbLp);
        barRow.addView(durationView, new LinearLayout.LayoutParams(Theme.dp(c, 34), -2));

        content.addView(barRow, new LinearLayout.LayoutParams(-1, -2));

        Theme.attachPressScale(this, 0.985f);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                openSessionApp();
            }
        });
    }

    void startListening() {
        if (registered) return;
        try {
            sessionManager = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (sessionManager == null) return;
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, null, handler);
            registered = true;
            refreshSessions();
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS media listener failed: " + t);
        }
    }

    void stopListening() {
        handler.removeCallbacks(progressTicker);
        detachController();
        if (registered && sessionManager != null) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Throwable ignored) {}
        }
        registered = false;
    }

    void refreshSessions() {
        if (sessionManager == null) return;
        try {
            List<MediaController> list = sessionManager.getActiveSessions(null);
            pickController(list);
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS getActiveSessions failed: " + t);
        }
    }

    private void pickController(List<MediaController> controllers) {
        MediaController chosen = null;
        if (controllers != null) {
            for (MediaController mc : controllers) {
                PlaybackState ps = mc.getPlaybackState();
                if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) {
                    chosen = mc;
                    break;
                }
                if (chosen == null) chosen = mc;
            }
        }
        if (chosen != activeController) {
            detachController();
            activeController = chosen;
            if (activeController != null) {
                try {
                    activeController.registerCallback(controllerCallback, handler);
                } catch (Throwable ignored) {}
            }
        }
        renderState();
    }

    private void detachController() {
        if (activeController != null) {
            try {
                activeController.unregisterCallback(controllerCallback);
            } catch (Throwable ignored) {}
            activeController = null;
        }
    }

    private void renderState() {
        if (activeController == null) {
            handler.removeCallbacks(progressTicker);
            setVisibility(View.GONE);
            return;
        }

        MediaMetadata meta = activeController.getMetadata();
        if (meta == null) {
            handler.removeCallbacks(progressTicker);
            setVisibility(View.GONE);
            return;
        }

        CharSequence title = meta.getText(MediaMetadata.METADATA_KEY_TITLE);
        CharSequence artist = meta.getText(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null || artist.length() == 0) {
            artist = meta.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        }
        titleView.setText(title != null && title.length() > 0 ? title : "Media");
        artistView.setText(artist != null ? artist : "");
        appChip.setText(resolveAppLabel(activeController.getPackageName()));

        Bitmap art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);

        int artId = art == null ? 0 : System.identityHashCode(art);
        if (artId != lastArtId) {
            lastArtId = artId;
            artView.setImageBitmap(art);
            extractAccent(art);
        }

        noteIcon.setIconColor(accentColor);
        progressBar.setAccentColor(accentColor);

        boolean playing = isPlaying();
        playPauseIv.setImageDrawable(Icons.make(ctx, playing ? Icons.PAUSE : Icons.PLAY, onAccentColor, 20));
        // Pixel OS morph: rounded square when playing, circle when paused
        playPauseBtn.setBackground(Theme.rippleRounded(
            ctx, accentColor, playing ? 15 : 23, 0x30000000));

        trackDurationMs = Math.max(0L, meta.getLong(MediaMetadata.METADATA_KEY_DURATION));
        if (trackDurationMs > 0) {
            durationView.setText(formatTime(trackDurationMs));
            progressBar.setVisibility(View.VISIBLE);
            elapsedView.setVisibility(View.VISIBLE);
            durationView.setVisibility(View.VISIBLE);
        } else {
            progressBar.setVisibility(View.GONE);
            elapsedView.setVisibility(View.GONE);
            durationView.setVisibility(View.GONE);
        }

        setVisibility(View.VISIBLE);
        updateProgressOnly();
        handler.removeCallbacks(progressTicker);
        if (playing && registered) {
            handler.postDelayed(progressTicker, 500L);
        }
    }

    /**
     * Samples a bright Material-You pastel accent from the album art bitmap.
     */
    private void extractAccent(Bitmap art) {
        if (art == null || art.isRecycled()) {
            accentColor = Theme.ACCENT;
            onAccentColor = Theme.ON_ACCENT;
            return;
        }
        try {
            int w = art.getWidth();
            int h = art.getHeight();
            int stepX = Math.max(1, w / 8);
            int stepY = Math.max(1, h / 8);
            float[] hsv = new float[3];
            float bestScore = -1f;
            float bestHue = 215f;
            float bestSat = 0.35f;

            for (int y = 0; y < h; y += stepY) {
                for (int x = 0; x < w; x += stepX) {
                    int pixel = art.getPixel(x, y);
                    Color.colorToHSV(pixel, hsv);
                    float score = hsv[1] * (1f - Math.abs(hsv[2] - 0.55f));
                    if (score > bestScore) {
                        bestScore = score;
                        bestHue = hsv[0];
                        bestSat = hsv[1];
                    }
                }
            }
            if (bestScore < 0.08f) {
                accentColor = Theme.ACCENT;
                onAccentColor = Theme.ON_ACCENT;
            } else {
                // Soft pastel tint for dark surfaces (Pixel style)
                accentColor = Color.HSVToColor(new float[] { bestHue, Math.min(0.45f, Math.max(0.22f, bestSat)), 0.96f });
                onAccentColor = Color.HSVToColor(new float[] { bestHue, Math.min(0.75f, Math.max(0.35f, bestSat)), 0.22f });
            }
        } catch (Throwable ignored) {
            accentColor = Theme.ACCENT;
            onAccentColor = Theme.ON_ACCENT;
        }
    }

    private void updateProgressOnly() {
        if (activeController == null || scrubbing || trackDurationMs <= 0) return;
        PlaybackState ps = activeController.getPlaybackState();
        if (ps == null) return;
        long pos = ps.getPosition();
        if (ps.getState() == PlaybackState.STATE_PLAYING) {
            long delta = SystemClock.elapsedRealtime() - ps.getLastPositionUpdateTime();
            pos += (long) (delta * ps.getPlaybackSpeed());
        }
        pos = Math.max(0L, Math.min(trackDurationMs, pos));
        progressBar.setFraction((float) pos / (float) trackDurationMs);
        elapsedView.setText(formatTime(pos));
    }

    private boolean isPlaying() {
        if (activeController == null) return false;
        PlaybackState ps = activeController.getPlaybackState();
        return ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
    }

    private void togglePlayback() {
        if (activeController == null) return;
        if (isPlaying()) {
            activeController.getTransportControls().pause();
        } else {
            activeController.getTransportControls().play();
        }
    }

    private void openSessionApp() {
        if (activeController == null) return;
        try {
            PendingIntent pi = activeController.getSessionActivity();
            if (pi != null) {
                pi.send();
                XposedHelpers.callMethod(ctx.getSystemService("statusbar"), "collapsePanels");
            }
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS openSessionApp failed: " + t);
        }
    }

    private String resolveAppLabel(String pkg) {
        if (pkg == null) return "Now playing";
        try {
            PackageManager pm = ctx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(ai);
            if (label != null && label.length() > 0) return label.toString();
        } catch (Throwable ignored) {}
        return pkg;
    }

    /**
     * Sleek 3.5dp Pixel media progress bar with a crisp vertical pill thumb.
     */
    private final class SlimProgressBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float fraction = 0f;
        private int barAccent = Theme.ACCENT;

        SlimProgressBar(Context c) {
            super(c);
        }

        void setAccentColor(int color) {
            if (barAccent != color) {
                barAccent = color;
                invalidate();
            }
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

            float cy = h * 0.5f;
            float trackH = Theme.dpf(getContext(), 3.2f);
            float trackR = trackH * 0.5f;
            float thumbW = Theme.dpf(getContext(), 4.5f);
            float thumbH = Theme.dpf(getContext(), scrubbing ? 16f : 13f);
            float pad = thumbW * 0.5f + Theme.dpf(getContext(), 1f);
            float usableW = Math.max(1f, w - pad * 2f);
            float thumbX = pad + usableW * fraction;

            paint.setStyle(Paint.Style.FILL);
            // Inactive track
            paint.setColor(0x4DFFFFFF);
            canvas.drawRoundRect(new RectF(pad, cy - trackR, w - pad, cy + trackR), trackR, trackR, paint);

            // Active track
            paint.setColor(barAccent);
            float gap = Theme.dpf(getContext(), 4f);
            float activeEnd = Math.max(pad, thumbX - gap);
            if (activeEnd > pad) {
                canvas.drawRoundRect(new RectF(pad, cy - trackR, activeEnd, cy + trackR), trackR, trackR, paint);
            }

            // Vertical pill thumb (Material 3 Expressive / Pixel style)
            paint.setColor(0xFFFFFFFF);
            canvas.drawRoundRect(
                new RectF(thumbX - thumbW * 0.5f, cy - thumbH * 0.5f, thumbX + thumbW * 0.5f, cy + thumbH * 0.5f),
                thumbW * 0.5f, thumbW * 0.5f, paint
            );
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                scrubbing = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                updateFromX(e.getX());
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                updateFromX(e.getX());
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                scrubbing = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (activeController != null && trackDurationMs > 0) {
                    activeController.getTransportControls().seekTo((long) (fraction * trackDurationMs));
                }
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

        private void updateFromX(float x) {
            float w = getWidth();
            if (w <= 0) return;
            fraction = Math.max(0f, Math.min(1f, x / w));
            if (trackDurationMs > 0) {
                elapsedView.setText(formatTime((long) (fraction * trackDurationMs)));
            }
            invalidate();
        }
    }

    private static FrameLayout iconButton(Context c, int iconKind, int iconColor, int sizeDp) {
        FrameLayout btn = new FrameLayout(c);
        btn.setBackground(Theme.rippleRounded(c, 0x00000000, sizeDp * 0.5f, Theme.RIPPLE_LIGHT));
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(Icons.make(c, iconKind, iconColor, 20));
        btn.addView(iv, new LayoutParams(Theme.dp(c, 20), Theme.dp(c, 20), Gravity.CENTER));
        Theme.attachPressScale(btn, 0.86f);
        return btn;
    }

    private static TextView timeLabel(Context c) {
        TextView tv = new TextView(c);
        tv.setTypeface(Theme.FONT_REGULAR);
        tv.setTextSize(10.5f);
        tv.setTextColor(0xCCFFFFFF);
        tv.setText("0:00");
        tv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return tv;
    }

    private static String formatTime(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long min = totalSec / 60L;
        long sec = totalSec % 60L;
        return min + ":" + (sec < 10 ? "0" : "") + sec;
    }
}
