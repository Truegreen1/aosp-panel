package dev.aospqs;

import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.util.List;

/**
 * Pixel-style Media Player card powered by Android's MediaSessionManager.
 * Running inside com.android.systemui allows direct access to active media sessions.
 * Hides itself cleanly (View.GONE) when no media session is active.
 */
final class MediaCard extends FrameLayout {
    private final Context ctx;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final ImageView artView;
    private final TextView appChip;
    private final TextView titleView;
    private final TextView artistView;
    private final Icons.VectorIcon playPauseIcon;
    private final FrameLayout playPauseBtn;
    private final SeekBar progressBar;
    private final TextView elapsedView;
    private final TextView durationView;

    private MediaSessionManager sessionManager;
    private MediaController activeController;
    private boolean registered = false;
    private boolean scrubbing = false;
    private long trackDurationMs = 0L;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            updateProgressOnly();
            if (isPlaying() && getVisibility() == View.VISIBLE && registered) {
                handler.postDelayed(this, 1000L);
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

        // Round-clip album art cleanly (API 21+)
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
        artView.setAlpha(0.55f);
        addView(artView, new LayoutParams(-1, -1));

        // Dark readability scrim gradient over album art
        View scrim = new View(c);
        GradientDrawable scrimGrad = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { 0x6612151A, 0xCC12151A, 0xF212151A }
        );
        scrim.setBackground(scrimGrad);
        addView(scrim, new LayoutParams(-1, -1));

        // Foreground layout
        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Theme.dp(c, 16), Theme.dp(c, 14), Theme.dp(c, 16), Theme.dp(c, 12));
        addView(content, new LayoutParams(-1, -2));

        // Top row: music note + app name chip
        LinearLayout topRow = new LinearLayout(c);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView noteIv = new ImageView(c);
        noteIv.setImageDrawable(Icons.make(c, Icons.MUSIC_NOTE, Theme.ACCENT, 16));
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(Theme.dp(c, 16), Theme.dp(c, 16));
        noteLp.rightMargin = Theme.dp(c, 6);
        topRow.addView(noteIv, noteLp);

        appChip = new TextView(c);
        appChip.setTypeface(Theme.FONT_MEDIUM);
        appChip.setTextSize(11.5f);
        appChip.setTextColor(Theme.ON_ACCENT_SOFT);
        appChip.setSingleLine(true);
        topRow.addView(appChip, new LinearLayout.LayoutParams(0, -2, 1f));

        content.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        // Middle row: track metadata + Play/Pause accent pill
        LinearLayout midRow = new LinearLayout(c);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        midRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(-1, -2);
        midLp.topMargin = Theme.dp(c, 10);
        midLp.bottomMargin = Theme.dp(c, 10);

        LinearLayout textCol = new LinearLayout(c);
        textCol.setOrientation(LinearLayout.VERTICAL);

        titleView = new TextView(c);
        titleView.setTypeface(Theme.FONT_MEDIUM);
        titleView.setTextSize(15.5f);
        titleView.setTextColor(Theme.ON_SURFACE);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView, new LinearLayout.LayoutParams(-1, -2));

        artistView = new TextView(c);
        artistView.setTypeface(Theme.FONT_REGULAR);
        artistView.setTextSize(13f);
        artistView.setTextColor(Theme.ON_SURFACE_MUTED);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(artistView, new LinearLayout.LayoutParams(-1, -2));

        midRow.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        // Transport controls on the right
        LinearLayout controls = new LinearLayout(c);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout prevBtn = iconButton(c, Icons.PREV, Theme.ON_SURFACE, 36, 0, Theme.RIPPLE_LIGHT);
        prevBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (activeController != null) {
                    activeController.getTransportControls().skipToPrevious();
                }
            }
        });
        controls.addView(prevBtn, new LinearLayout.LayoutParams(Theme.dp(c, 36), Theme.dp(c, 36)));

        playPauseBtn = new FrameLayout(c);
        playPauseBtn.setBackground(Theme.rippleRounded(c, Theme.ACCENT, 16, Theme.RIPPLE_DARK));
        playPauseIcon = new Icons.VectorIcon(Icons.PLAY, Theme.ON_ACCENT, Theme.dp(c, 22));
        ImageView ppIv = new ImageView(c);
        ppIv.setImageDrawable(playPauseIcon);
        playPauseBtn.addView(ppIv, new LayoutParams(Theme.dp(c, 22), Theme.dp(c, 22), Gravity.CENTER));
        Theme.attachPressScale(playPauseBtn, 0.90f);
        playPauseBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlayback();
            }
        });
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(Theme.dp(c, 48), Theme.dp(c, 44));
        ppLp.leftMargin = Theme.dp(c, 4);
        ppLp.rightMargin = Theme.dp(c, 4);
        controls.addView(playPauseBtn, ppLp);

        FrameLayout nextBtn = iconButton(c, Icons.NEXT, Theme.ON_SURFACE, 36, 0, Theme.RIPPLE_LIGHT);
        nextBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (activeController != null) {
                    activeController.getTransportControls().skipToNext();
                }
            }
        });
        controls.addView(nextBtn, new LinearLayout.LayoutParams(Theme.dp(c, 36), Theme.dp(c, 36)));

        midRow.addView(controls, new LinearLayout.LayoutParams(-2, -2));
        content.addView(midRow, midLp);

        // Bottom row: elapsed + seekbar + duration
        LinearLayout barRow = new LinearLayout(c);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setGravity(Gravity.CENTER_VERTICAL);

        elapsedView = timeLabel(c);
        durationView = timeLabel(c);

        progressBar = new SeekBar(c);
        progressBar.setPadding(0, 0, 0, 0);
        progressBar.setThumb(null);
        LayerDrawable track = new LayerDrawable(new Drawable[] {
            Theme.rounded(c, 0x44FFFFFF, 2),
            new ClipDrawable(Theme.rounded(c, Theme.ACCENT, 2), Gravity.LEFT, ClipDrawable.HORIZONTAL)
        });
        track.setId(0, android.R.id.background);
        track.setId(1, android.R.id.progress);
        progressBar.setProgressDrawable(track);

        progressBar.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            }
        });
        progressBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && trackDurationMs > 0) {
                    elapsedView.setText(formatTime(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                scrubbing = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                scrubbing = false;
                if (activeController != null && trackDurationMs > 0) {
                    activeController.getTransportControls().seekTo(bar.getProgress());
                }
            }
        });

        barRow.addView(elapsedView, new LinearLayout.LayoutParams(Theme.dp(c, 36), -2));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(0, Theme.dp(c, 20), 1f);
        pbLp.leftMargin = Theme.dp(c, 6);
        pbLp.rightMargin = Theme.dp(c, 6);
        barRow.addView(progressBar, pbLp);
        durationView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        barRow.addView(durationView, new LinearLayout.LayoutParams(Theme.dp(c, 36), -2));

        content.addView(barRow, new LinearLayout.LayoutParams(-1, -2));

        // Tap card background to open active media app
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
            // Prefer currently playing session, otherwise first available session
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
        if (title == null || title.length() == 0) {
            title = "Media";
        }
        titleView.setText(title);
        artistView.setText(artist != null ? artist : "");
        appChip.setText(resolveAppLabel(activeController.getPackageName()));

        Bitmap art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        artView.setImageBitmap(art);

        trackDurationMs = Math.max(0L, meta.getLong(MediaMetadata.METADATA_KEY_DURATION));
        boolean playing = isPlaying();
        playPauseIcon.setIconColor(Theme.ON_ACCENT);
        playPauseBtn.removeAllViews();
        ImageView ppIv = new ImageView(ctx);
        ppIv.setImageDrawable(Icons.make(ctx, playing ? Icons.PAUSE : Icons.PLAY, Theme.ON_ACCENT, 22));
        playPauseBtn.addView(ppIv, new LayoutParams(Theme.dp(ctx, 22), Theme.dp(ctx, 22), Gravity.CENTER));
        playPauseBtn.setBackground(Theme.rippleRounded(ctx, Theme.ACCENT, playing ? 14 : 22, Theme.RIPPLE_DARK));

        if (trackDurationMs > 0) {
            progressBar.setMax((int) Math.min(Integer.MAX_VALUE, trackDurationMs));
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
            handler.postDelayed(progressTicker, 1000L);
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
        progressBar.setProgress((int) Math.min(Integer.MAX_VALUE, pos));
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

    private static FrameLayout iconButton(Context c, int iconKind, int iconColor, int sizeDp, int bgColor, int rippleColor) {
        FrameLayout btn = new FrameLayout(c);
        if (bgColor != 0) {
            btn.setBackground(Theme.rippleRounded(c, bgColor, sizeDp * 0.5f, rippleColor));
        } else {
            btn.setBackground(Theme.rippleRounded(c, 0x00000000, sizeDp * 0.5f, rippleColor));
        }
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(Icons.make(c, iconKind, iconColor, 20));
        btn.addView(iv, new LayoutParams(Theme.dp(c, 20), Theme.dp(c, 20), Gravity.CENTER));
        Theme.attachPressScale(btn, 0.88f);
        return btn;
    }

    private static TextView timeLabel(Context c) {
        TextView tv = new TextView(c);
        tv.setTypeface(Theme.FONT_REGULAR);
        tv.setTextSize(10.5f);
        tv.setTextColor(Theme.ON_SURFACE_MUTED);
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
