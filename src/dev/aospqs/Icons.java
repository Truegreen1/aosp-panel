package dev.aospqs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Pixel / Material Symbols Rounded vector icons drawn on Canvas.
 * Includes built-in icons for all standard AOSP / Samsung Quick Settings specs
 * so Available tiles in Edit Mode are never blank circles.
 */
final class Icons {
    static final int SUN              = 1;
    static final int AUTO_BRIGHT      = 2;
    static final int SETTINGS         = 3;
    static final int POWER            = 4;
    static final int PLAY             = 5;
    static final int PAUSE            = 6;
    static final int PREV             = 7;
    static final int NEXT             = 8;
    static final int MUSIC_NOTE       = 9;
    static final int EDIT             = 10;
    static final int PLUS             = 11;
    static final int CLOSE            = 12;
    static final int BACK             = 13;

    // Tile spec icons
    static final int WIFI             = 20;
    static final int BLUETOOTH        = 21;
    static final int CELL             = 22;
    static final int FLASHLIGHT       = 23;
    static final int DND              = 24;
    static final int ALARM            = 25;
    static final int AIRPLANE         = 26;
    static final int CONTROLS         = 27;
    static final int WALLET           = 28;
    static final int ROTATION         = 29;
    static final int BATTERY          = 30;
    static final int CAST             = 31;
    static final int SCREENRECORD     = 32;
    static final int MIC              = 33;
    static final int CAMERA           = 34;
    static final int LOCATION         = 35;
    static final int HOTSPOT          = 36;
    static final int INVERSION        = 37;
    static final int DARK_MODE        = 38;
    static final int WORK             = 39;
    static final int NIGHT_LIGHT      = 40;
    static final int REVERSE          = 41;
    static final int REDUCE_BRIGHT    = 42;
    static final int QR_SCAN          = 43;
    static final int ONEHANDED        = 44;
    static final int COLOR_CORRECTION = 45;
    static final int FONT_SIZE        = 46;
    static final int HEARING          = 47;
    static final int NOTES            = 48;
    static final int NFC              = 49;
    static final int SOUND            = 50;
    static final int SYNC             = 51;
    static final int AOD              = 52;
    static final int DOLBY            = 53;
    static final int GRID_GENERIC     = 54;

    private Icons() {}

    static Drawable make(Context c, int kind, int color, int sizeDp) {
        return new VectorIcon(kind, color, Theme.dp(c, sizeDp));
    }

    static Drawable makeForSpec(Context c, String spec, int color, int sizeDp) {
        return make(c, kindForSpec(spec), color, sizeDp);
    }

    static int kindForSpec(String spec) {
        if (spec == null) return GRID_GENERIC;
        String s = spec.toLowerCase();
        if (s.contains("wifi") || s.contains("internet")) return WIFI;
        if (s.equals("bt") || s.contains("bluetooth")) return BLUETOOTH;
        if (s.contains("cell") || s.contains("mobiledata") || s.contains("data")) return CELL;
        if (s.contains("flash") || s.contains("torch")) return FLASHLIGHT;
        if (s.contains("dnd") || s.contains("modes")) return DND;
        if (s.contains("alarm")) return ALARM;
        if (s.contains("airplane") || s.contains("flight")) return AIRPLANE;
        if (s.contains("control") || s.contains("device")) return CONTROLS;
        if (s.contains("wallet") || s.contains("pay")) return WALLET;
        if (s.contains("rotation") || s.contains("rotate") || s.contains("portrait")) return ROTATION;
        if (s.contains("reverse") || s.contains("powershare")) return REVERSE;
        if (s.contains("battery") || s.contains("saver") || s.contains("power")) return BATTERY;
        if (s.contains("cast") || s.contains("smartview") || s.contains("mirror")) return CAST;
        if (s.contains("screenrecord") || s.contains("screencapture") || s.contains("record")) return SCREENRECORD;
        if (s.contains("mic")) return MIC;
        if (s.contains("camera")) return CAMERA;
        if (s.contains("location") || s.contains("gps")) return LOCATION;
        if (s.contains("hotspot") || s.contains("tether")) return HOTSPOT;
        if (s.contains("inversion")) return INVERSION;
        if (s.contains("dark") || s.contains("ui_mode_night")) return DARK_MODE;
        if (s.contains("work")) return WORK;
        if (s.contains("night") || s.contains("bluelight") || s.contains("eyecomfort")) return NIGHT_LIGHT;
        if (s.contains("reduce_bright") || s.contains("dim")) return REDUCE_BRIGHT;
        if (s.contains("qr")) return QR_SCAN;
        if (s.contains("onehand")) return ONEHANDED;
        if (s.contains("color_correction") || s.contains("colour")) return COLOR_CORRECTION;
        if (s.contains("font")) return FONT_SIZE;
        if (s.contains("hearing")) return HEARING;
        if (s.contains("note")) return NOTES;
        if (s.contains("nfc")) return NFC;
        if (s.contains("sound") || s.contains("mute") || s.contains("ring") || s.contains("vibrate")) return SOUND;
        if (s.contains("sync")) return SYNC;
        if (s.contains("aod") || s.contains("always")) return AOD;
        if (s.contains("dolby") || s.contains("atmos")) return DOLBY;
        return GRID_GENERIC;
    }

    static final class VectorIcon extends Drawable {
        private final int kind;
        private final int sizePx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int color;

        VectorIcon(int kind, int color, int sizePx) {
            this.kind = kind;
            this.color = color;
            this.sizePx = sizePx;
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setIconColor(int color) {
            if (this.color != color) {
                this.color = color;
                paint.setColor(color);
                invalidateSelf();
            }
        }

        @Override
        public int getIntrinsicWidth() { return sizePx; }

        @Override
        public int getIntrinsicHeight() { return sizePx; }

        @Override
        public void draw(Canvas canvas) {
            int w = getBounds().width();
            int h = getBounds().height();
            float s = Math.min(w, h);
            if (s <= 0) return;

            canvas.save();
            canvas.translate(getBounds().left + (w - s) * 0.5f, getBounds().top + (h - s) * 0.5f);
            float cx = s * 0.5f;
            float cy = s * 0.5f;
            float stroke = s * 0.088f;
            paint.setColor(color);

            switch (kind) {
                case SUN: drawSun(canvas, cx, cy, s, stroke); break;
                case AUTO_BRIGHT: drawAutoBrightness(canvas, cx, cy, s, stroke); break;
                case SETTINGS: drawSettings(canvas, cx, cy, s, stroke); break;
                case POWER: drawPower(canvas, cx, cy, s, stroke); break;
                case PLAY: drawPlay(canvas, cx, cy, s); break;
                case PAUSE: drawPause(canvas, cx, cy, s); break;
                case PREV: drawSkip(canvas, cx, cy, s, true); break;
                case NEXT: drawSkip(canvas, cx, cy, s, false); break;
                case MUSIC_NOTE: drawMusicNote(canvas, cx, cy, s); break;
                case EDIT: drawEdit(canvas, cx, cy, s, stroke); break;
                case PLUS: drawPlus(canvas, cx, cy, s, stroke); break;
                case CLOSE: drawClose(canvas, cx, cy, s, stroke); break;
                case BACK: drawBack(canvas, cx, cy, s, stroke); break;
                case WIFI: drawWifi(canvas, cx, cy, s, stroke); break;
                case BLUETOOTH: drawBluetooth(canvas, cx, cy, s, stroke); break;
                case CELL: drawCell(canvas, cx, cy, s, stroke); break;
                case FLASHLIGHT: drawFlashlight(canvas, cx, cy, s, stroke); break;
                case DND: drawDnd(canvas, cx, cy, s, stroke); break;
                case ALARM: drawAlarm(canvas, cx, cy, s, stroke); break;
                case AIRPLANE: drawAirplane(canvas, cx, cy, s); break;
                case CONTROLS: drawControls(canvas, cx, cy, s, stroke); break;
                case WALLET: drawWallet(canvas, cx, cy, s, stroke); break;
                case ROTATION: drawRotation(canvas, cx, cy, s, stroke); break;
                case BATTERY: drawBattery(canvas, cx, cy, s, stroke); break;
                case CAST: drawCast(canvas, cx, cy, s, stroke); break;
                case SCREENRECORD: drawScreenRecord(canvas, cx, cy, s, stroke); break;
                case MIC: drawMic(canvas, cx, cy, s, stroke); break;
                case CAMERA: drawCamera(canvas, cx, cy, s, stroke); break;
                case LOCATION: drawLocation(canvas, cx, cy, s, stroke); break;
                case HOTSPOT: drawHotspot(canvas, cx, cy, s, stroke); break;
                case INVERSION: drawInversion(canvas, cx, cy, s, stroke); break;
                case DARK_MODE: drawMoon(canvas, cx, cy, s, stroke); break;
                case WORK: drawWork(canvas, cx, cy, s, stroke); break;
                case NIGHT_LIGHT: drawNightLight(canvas, cx, cy, s, stroke); break;
                case REVERSE: drawReverse(canvas, cx, cy, s, stroke); break;
                case REDUCE_BRIGHT: drawReduceBright(canvas, cx, cy, s, stroke); break;
                case QR_SCAN: drawQrScan(canvas, cx, cy, s, stroke); break;
                case ONEHANDED: drawOneHanded(canvas, cx, cy, s, stroke); break;
                case COLOR_CORRECTION: drawColorCorrection(canvas, cx, cy, s, stroke); break;
                case FONT_SIZE: drawFontSize(canvas, cx, cy, s, stroke); break;
                case HEARING: drawHearing(canvas, cx, cy, s, stroke); break;
                case NOTES: drawNotes(canvas, cx, cy, s, stroke); break;
                case NFC: drawNfc(canvas, cx, cy, s, stroke); break;
                case SOUND: drawSound(canvas, cx, cy, s, stroke); break;
                case SYNC: drawSync(canvas, cx, cy, s, stroke); break;
                case AOD: drawAod(canvas, cx, cy, s, stroke); break;
                case DOLBY: drawDolby(canvas, cx, cy, s, stroke); break;
                default: drawGridGeneric(canvas, cx, cy, s, stroke); break;
            }
            canvas.restore();
        }

        private void drawSun(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, s * 0.22f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                canvas.drawLine(
                    cx + (float) Math.cos(a) * s * 0.31f,
                    cy + (float) Math.sin(a) * s * 0.31f,
                    cx + (float) Math.cos(a) * s * 0.42f,
                    cy + (float) Math.sin(a) * s * 0.42f,
                    paint
                );
            }
        }

        private void drawAutoBrightness(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawCircle(cx, cy, s * 0.29f, paint);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                canvas.drawLine(
                    cx + (float) Math.cos(a) * s * 0.36f,
                    cy + (float) Math.sin(a) * s * 0.36f,
                    cx + (float) Math.cos(a) * s * 0.44f,
                    cy + (float) Math.sin(a) * s * 0.44f,
                    paint
                );
            }
            Path aPath = new Path();
            aPath.moveTo(cx - s * 0.11f, cy + s * 0.13f);
            aPath.lineTo(cx, cy - s * 0.13f);
            aPath.lineTo(cx + s * 0.11f, cy + s * 0.13f);
            canvas.drawPath(aPath, paint);
            canvas.drawLine(cx - s * 0.07f, cy + s * 0.04f, cx + s * 0.07f, cy + s * 0.04f, paint);
        }

        private void drawSettings(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.15f);
            canvas.drawCircle(cx, cy, s * 0.25f, paint);
            paint.setStrokeWidth(stroke * 1.75f);
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3.0;
                canvas.drawLine(
                    cx + (float) Math.cos(a) * s * 0.29f,
                    cy + (float) Math.sin(a) * s * 0.29f,
                    cx + (float) Math.cos(a) * s * 0.37f,
                    cy + (float) Math.sin(a) * s * 0.37f,
                    paint
                );
            }
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawCircle(cx, cy, s * 0.105f, paint);
        }

        private void drawPower(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.05f);
            canvas.drawArc(new RectF(cx - s * 0.29f, cy - s * 0.25f, cx + s * 0.29f, cy + s * 0.33f), -52f, 284f, false, paint);
            canvas.drawLine(cx, cy - s * 0.37f, cx, cy - s * 0.02f, paint);
        }

        private void drawPlay(Canvas canvas, float cx, float cy, float s) {
            paint.setStyle(Paint.Style.FILL);
            Path p = new Path();
            p.moveTo(cx - s * 0.18f, cy - s * 0.27f);
            p.lineTo(cx + s * 0.27f, cy);
            p.lineTo(cx - s * 0.18f, cy + s * 0.27f);
            p.close();
            canvas.drawPath(p, paint);
        }

        private void drawPause(Canvas canvas, float cx, float cy, float s) {
            paint.setStyle(Paint.Style.FILL);
            float r = s * 0.06f;
            canvas.drawRoundRect(new RectF(cx - s * 0.24f, cy - s * 0.27f, cx - s * 0.07f, cy + s * 0.27f), r, r, paint);
            canvas.drawRoundRect(new RectF(cx + s * 0.07f, cy - s * 0.27f, cx + s * 0.24f, cy + s * 0.27f), r, r, paint);
        }

        private void drawSkip(Canvas canvas, float cx, float cy, float s, boolean prev) {
            paint.setStyle(Paint.Style.FILL);
            canvas.save();
            if (prev) canvas.scale(-1f, 1f, cx, cy);
            Path p = new Path();
            p.moveTo(cx - s * 0.25f, cy - s * 0.24f);
            p.lineTo(cx + s * 0.10f, cy);
            p.lineTo(cx - s * 0.25f, cy + s * 0.24f);
            p.close();
            canvas.drawPath(p, paint);
            canvas.drawRoundRect(new RectF(cx + s * 0.14f, cy - s * 0.24f, cx + s * 0.26f, cy + s * 0.24f), s * 0.05f, s * 0.05f, paint);
            canvas.restore();
        }

        private void drawMusicNote(Canvas canvas, float cx, float cy, float s) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx - s * 0.12f, cy + s * 0.19f, s * 0.145f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(s * 0.10f);
            canvas.drawLine(cx + s * 0.01f, cy + s * 0.18f, cx + s * 0.01f, cy - s * 0.28f, paint);
            canvas.drawLine(cx + s * 0.01f, cy - s * 0.28f, cx + s * 0.26f, cy - s * 0.20f, paint);
        }

        private void drawEdit(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.05f);
            Path p = new Path();
            p.moveTo(cx - s * 0.28f, cy + s * 0.28f);
            p.lineTo(cx - s * 0.22f, cy + s * 0.05f);
            p.lineTo(cx + s * 0.14f, cy - s * 0.30f);
            p.lineTo(cx + s * 0.30f, cy - s * 0.14f);
            p.lineTo(cx - s * 0.05f, cy + s * 0.22f);
            p.close();
            canvas.drawPath(p, paint);
            canvas.drawLine(cx + s * 0.05f, cy - s * 0.21f, cx + s * 0.21f, cy - s * 0.05f, paint);
        }

        private void drawPlus(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.3f);
            canvas.drawLine(cx - s * 0.26f, cy, cx + s * 0.26f, cy, paint);
            canvas.drawLine(cx, cy - s * 0.26f, cx, cy + s * 0.26f, paint);
        }

        private void drawClose(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.25f);
            canvas.drawLine(cx - s * 0.24f, cy - s * 0.24f, cx + s * 0.24f, cy + s * 0.24f, paint);
            canvas.drawLine(cx + s * 0.24f, cy - s * 0.24f, cx - s * 0.24f, cy + s * 0.24f, paint);
        }

        private void drawBack(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.1f);
            canvas.drawLine(cx + s * 0.28f, cy, cx - s * 0.26f, cy, paint);
            Path p = new Path();
            p.moveTo(cx - s * 0.02f, cy - s * 0.26f);
            p.lineTo(cx - s * 0.28f, cy);
            p.lineTo(cx - s * 0.02f, cy + s * 0.26f);
            canvas.drawPath(p, paint);
        }

        private void drawWifi(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.0f);
            float base = cy + s * 0.28f;
            canvas.drawArc(new RectF(cx - s * 0.38f, base - s * 0.56f, cx + s * 0.38f, base + s * 0.20f), -135f, 90f, false, paint);
            canvas.drawArc(new RectF(cx - s * 0.25f, base - s * 0.38f, cx + s * 0.25f, base + s * 0.12f), -135f, 90f, false, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, base - s * 0.03f, s * 0.065f, paint);
        }

        private void drawBluetooth(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.0f);
            Path p = new Path();
            p.moveTo(cx - s * 0.16f, cy - s * 0.16f);
            p.lineTo(cx + s * 0.18f, cy + s * 0.16f);
            p.lineTo(cx, cy + s * 0.34f);
            p.lineTo(cx, cy - s * 0.34f);
            p.lineTo(cx + s * 0.18f, cy - s * 0.16f);
            p.lineTo(cx - s * 0.16f, cy + s * 0.16f);
            canvas.drawPath(p, paint);
        }

        private void drawCell(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.0f);
            canvas.drawLine(cx - s * 0.12f, cy - s * 0.28f, cx - s * 0.12f, cy + s * 0.26f, paint);
            canvas.drawLine(cx - s * 0.24f, cy - s * 0.14f, cx - s * 0.12f, cy - s * 0.28f, paint);
            canvas.drawLine(cx, cy - s * 0.14f, cx - s * 0.12f, cy - s * 0.28f, paint);
            canvas.drawLine(cx + s * 0.12f, cy + s * 0.28f, cx + s * 0.12f, cy - s * 0.26f, paint);
            canvas.drawLine(cx, cy + s * 0.14f, cx + s * 0.12f, cy + s * 0.28f, paint);
            canvas.drawLine(cx + s * 0.24f, cy + s * 0.14f, cx + s * 0.12f, cy + s * 0.28f, paint);
        }

        private void drawFlashlight(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(new RectF(cx - s * 0.19f, cy - s * 0.34f, cx + s * 0.19f, cy - s * 0.20f), s * 0.04f, s * 0.04f, paint);
            Path p = new Path();
            p.moveTo(cx - s * 0.19f, cy - s * 0.16f);
            p.lineTo(cx + s * 0.19f, cy - s * 0.16f);
            p.lineTo(cx + s * 0.11f, cy - s * 0.02f);
            p.lineTo(cx + s * 0.11f, cy + s * 0.32f);
            p.lineTo(cx - s * 0.11f, cy + s * 0.32f);
            p.lineTo(cx - s * 0.11f, cy - s * 0.02f);
            p.close();
            canvas.drawPath(p, paint);
        }

        private void drawDnd(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.0f);
            canvas.drawCircle(cx, cy, s * 0.31f, paint);
            canvas.drawLine(cx - s * 0.16f, cy, cx + s * 0.16f, cy, paint);
        }

        private void drawAlarm(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawCircle(cx, cy + s * 0.04f, s * 0.26f, paint);
            canvas.drawLine(cx - s * 0.30f, cy - s * 0.20f, cx - s * 0.16f, cy - s * 0.31f, paint);
            canvas.drawLine(cx + s * 0.30f, cy - s * 0.20f, cx + s * 0.16f, cy - s * 0.31f, paint);
            canvas.drawLine(cx, cy + s * 0.04f, cx, cy - s * 0.10f, paint);
            canvas.drawLine(cx, cy + s * 0.04f, cx + s * 0.10f, cy + s * 0.10f, paint);
        }

        private void drawAirplane(Canvas canvas, float cx, float cy, float s) {
            paint.setStyle(Paint.Style.FILL);
            Path p = new Path();
            p.moveTo(cx, cy - s * 0.34f);
            p.lineTo(cx + s * 0.07f, cy - s * 0.10f);
            p.lineTo(cx + s * 0.34f, cy + s * 0.06f);
            p.lineTo(cx + s * 0.34f, cy + s * 0.14f);
            p.lineTo(cx + s * 0.07f, cy + s * 0.06f);
            p.lineTo(cx + s * 0.07f, cy + s * 0.24f);
            p.lineTo(cx + s * 0.16f, cy + s * 0.31f);
            p.lineTo(cx + s * 0.16f, cy + s * 0.36f);
            p.lineTo(cx, cy + s * 0.31f);
            p.lineTo(cx - s * 0.16f, cy + s * 0.36f);
            p.lineTo(cx - s * 0.16f, cy + s * 0.31f);
            p.lineTo(cx - s * 0.07f, cy + s * 0.24f);
            p.lineTo(cx - s * 0.07f, cy + s * 0.06f);
            p.lineTo(cx - s * 0.34f, cy + s * 0.14f);
            p.lineTo(cx - s * 0.34f, cy + s * 0.06f);
            p.lineTo(cx - s * 0.07f, cy - s * 0.10f);
            p.close();
            canvas.drawPath(p, paint);
        }

        private void drawControls(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            Path p = new Path();
            p.moveTo(cx - s * 0.28f, cy + s * 0.02f);
            p.lineTo(cx, cy - s * 0.26f);
            p.lineTo(cx + s * 0.28f, cy + s * 0.02f);
            canvas.drawPath(p, paint);
            canvas.drawRect(new RectF(cx - s * 0.20f, cy - s * 0.01f, cx + s * 0.20f, cy + s * 0.28f), paint);
        }

        private void drawWallet(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.30f, cy - s * 0.22f, cx + s * 0.30f, cy + s * 0.24f), s * 0.08f, s * 0.08f, paint);
            canvas.drawLine(cx - s * 0.30f, cy - s * 0.06f, cx + s * 0.30f, cy - s * 0.06f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx + s * 0.15f, cy + s * 0.09f, s * 0.045f, paint);
        }

        private void drawRotation(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawArc(new RectF(cx - s * 0.29f, cy - s * 0.29f, cx + s * 0.29f, cy + s * 0.29f), -40f, 260f, false, paint);
            canvas.drawLine(cx + s * 0.20f, cy - s * 0.20f, cx + s * 0.31f, cy - s * 0.14f, paint);
            canvas.drawLine(cx + s * 0.20f, cy - s * 0.20f, cx + s * 0.22f, cy - s * 0.32f, paint);
            canvas.drawRoundRect(new RectF(cx - s * 0.10f, cy - s * 0.16f, cx + s * 0.10f, cy + s * 0.16f), s * 0.04f, s * 0.04f, paint);
        }

        private void drawBattery(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.18f, cy - s * 0.24f, cx + s * 0.18f, cy + s * 0.31f), s * 0.05f, s * 0.05f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRect(new RectF(cx - s * 0.08f, cy - s * 0.32f, cx + s * 0.08f, cy - s * 0.24f), paint);
            canvas.drawLine(cx - s * 0.08f, cy + s * 0.04f, cx + s * 0.08f, cy + s * 0.04f, paint);
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(cx - s * 0.07f, cy + s * 0.04f, cx + s * 0.07f, cy + s * 0.04f, paint);
            canvas.drawLine(cx, cy - s * 0.04f, cx, cy + s * 0.12f, paint);
        }

        private void drawCast(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.9f);
            canvas.drawRoundRect(new RectF(cx - s * 0.31f, cy - s * 0.23f, cx + s * 0.31f, cy + s * 0.23f), s * 0.05f, s * 0.05f, paint);
            canvas.drawArc(new RectF(cx - s * 0.45f, cy + s * 0.09f, cx - s * 0.17f, cy + s * 0.37f), -90f, 90f, false, paint);
            canvas.drawArc(new RectF(cx - s * 0.39f, cy + s * 0.15f, cx - s * 0.23f, cy + s * 0.31f), -90f, 90f, false, paint);
        }

        private void drawScreenRecord(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawCircle(cx, cy, s * 0.30f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, s * 0.15f, paint);
        }

        private void drawMic(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.10f, cy - s * 0.31f, cx + s * 0.10f, cy + s * 0.05f), s * 0.10f, s * 0.10f, paint);
            canvas.drawArc(new RectF(cx - s * 0.21f, cy - s * 0.12f, cx + s * 0.21f, cy + s * 0.18f), 0f, 180f, false, paint);
            canvas.drawLine(cx, cy + s * 0.18f, cx, cy + s * 0.31f, paint);
        }

        private void drawCamera(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.31f, cy - s * 0.18f, cx + s * 0.31f, cy + s * 0.26f), s * 0.07f, s * 0.07f, paint);
            canvas.drawCircle(cx, cy + s * 0.04f, s * 0.11f, paint);
            canvas.drawLine(cx - s * 0.12f, cy - s * 0.25f, cx + s * 0.12f, cy - s * 0.25f, paint);
        }

        private void drawLocation(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            Path p = new Path();
            p.moveTo(cx, cy + s * 0.32f);
            p.quadTo(cx + s * 0.25f, cy + s * 0.04f, cx + s * 0.24f, cy - s * 0.08f);
            p.arcTo(new RectF(cx - s * 0.24f, cy - s * 0.32f, cx + s * 0.24f, cy + s * 0.16f), 0f, -180f, false);
            p.quadTo(cx - s * 0.25f, cy + s * 0.04f, cx, cy + s * 0.32f);
            canvas.drawPath(p, paint);
            canvas.drawCircle(cx, cy - s * 0.08f, s * 0.08f, paint);
        }

        private void drawHotspot(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.9f);
            canvas.drawArc(new RectF(cx - s * 0.32f, cy - s * 0.32f, cx + s * 0.32f, cy + s * 0.32f), -220f, 260f, false, paint);
            canvas.drawArc(new RectF(cx - s * 0.19f, cy - s * 0.19f, cx + s * 0.19f, cy + s * 0.19f), -220f, 260f, false, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, s * 0.07f, paint);
        }

        private void drawInversion(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawCircle(cx, cy, s * 0.28f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawArc(new RectF(cx - s * 0.28f, cy - s * 0.28f, cx + s * 0.28f, cy + s * 0.28f), -90f, 180f, true, paint);
        }

        private void drawMoon(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.FILL);
            Path p = new Path();
            p.addCircle(cx - s * 0.04f, cy, s * 0.26f, Path.Direction.CW);
            Path cut = new Path();
            cut.addCircle(cx + s * 0.10f, cy - s * 0.08f, s * 0.22f, Path.Direction.CW);
            p.op(cut, Path.Op.DIFFERENCE);
            canvas.drawPath(p, paint);
        }

        private void drawWork(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.29f, cy - s * 0.14f, cx + s * 0.29f, cy + s * 0.26f), s * 0.06f, s * 0.06f, paint);
            canvas.drawRoundRect(new RectF(cx - s * 0.11f, cy - s * 0.26f, cx + s * 0.11f, cy - s * 0.14f), s * 0.04f, s * 0.04f, paint);
        }

        private void drawNightLight(Canvas canvas, float cx, float cy, float s, float stroke) {
            drawMoon(canvas, cx - s * 0.04f, cy + s * 0.02f, s * 0.88f, stroke);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx + s * 0.22f, cy - s * 0.16f, s * 0.055f, paint);
        }

        private void drawReverse(Canvas canvas, float cx, float cy, float s, float stroke) {
            drawBattery(canvas, cx, cy, s * 0.92f, stroke);
        }

        private void drawReduceBright(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawCircle(cx, cy, s * 0.21f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, s * 0.08f, paint);
        }

        private void drawQrScan(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.9f);
            canvas.drawRect(new RectF(cx - s * 0.26f, cy - s * 0.26f, cx - s * 0.05f, cy - s * 0.05f), paint);
            canvas.drawRect(new RectF(cx + s * 0.05f, cy - s * 0.26f, cx + s * 0.26f, cy - s * 0.05f), paint);
            canvas.drawRect(new RectF(cx - s * 0.26f, cy + s * 0.05f, cx - s * 0.05f, cy + s * 0.26f), paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRect(new RectF(cx + s * 0.06f, cy + s * 0.06f, cx + s * 0.15f, cy + s * 0.15f), paint);
            canvas.drawRect(new RectF(cx + s * 0.18f, cy + s * 0.18f, cx + s * 0.26f, cy + s * 0.26f), paint);
        }

        private void drawOneHanded(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.18f, cy - s * 0.30f, cx + s * 0.18f, cy + s * 0.30f), s * 0.06f, s * 0.06f, paint);
            canvas.drawLine(cx, cy - s * 0.04f, cx, cy + s * 0.18f, paint);
            canvas.drawLine(cx - s * 0.08f, cy + s * 0.10f, cx, cy + s * 0.18f, paint);
            canvas.drawLine(cx + s * 0.08f, cy + s * 0.10f, cx, cy + s * 0.18f, paint);
        }

        private void drawColorCorrection(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawCircle(cx - s * 0.10f, cy + s * 0.06f, s * 0.16f, paint);
            canvas.drawCircle(cx + s * 0.10f, cy + s * 0.06f, s * 0.16f, paint);
            canvas.drawCircle(cx, cy - s * 0.10f, s * 0.16f, paint);
        }

        private void drawFontSize(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.05f);
            canvas.drawLine(cx - s * 0.29f, cy - s * 0.20f, cx + s * 0.03f, cy - s * 0.20f, paint);
            canvas.drawLine(cx - s * 0.13f, cy - s * 0.20f, cx - s * 0.13f, cy + s * 0.24f, paint);
            canvas.drawLine(cx + s * 0.08f, cy - s * 0.02f, cx + s * 0.30f, cy - s * 0.02f, paint);
            canvas.drawLine(cx + s * 0.19f, cy - s * 0.02f, cx + s * 0.19f, cy + s * 0.24f, paint);
        }

        private void drawHearing(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawArc(new RectF(cx - s * 0.20f, cy - s * 0.28f, cx + s * 0.20f, cy + s * 0.14f), 190f, 195f, false, paint);
            canvas.drawArc(new RectF(cx - s * 0.18f, cy + s * 0.06f, cx + s * 0.08f, cy + s * 0.30f), 0f, 150f, false, paint);
            canvas.drawCircle(cx, cy - s * 0.08f, s * 0.06f, paint);
        }

        private void drawNotes(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.24f, cy - s * 0.28f, cx + s * 0.24f, cy + s * 0.28f), s * 0.06f, s * 0.06f, paint);
            canvas.drawLine(cx - s * 0.12f, cy - s * 0.10f, cx + s * 0.12f, cy - s * 0.10f, paint);
            canvas.drawLine(cx - s * 0.12f, cy + s * 0.02f, cx + s * 0.12f, cy + s * 0.02f, paint);
            canvas.drawLine(cx - s * 0.12f, cy + s * 0.14f, cx + s * 0.04f, cy + s * 0.14f, paint);
        }

        private void drawNfc(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.28f, cy - s * 0.28f, cx + s * 0.28f, cy + s * 0.28f), s * 0.08f, s * 0.08f, paint);
            Path p = new Path();
            p.moveTo(cx - s * 0.12f, cy + s * 0.15f);
            p.lineTo(cx - s * 0.12f, cy - s * 0.15f);
            p.lineTo(cx + s * 0.12f, cy + s * 0.15f);
            p.lineTo(cx + s * 0.12f, cy - s * 0.15f);
            canvas.drawPath(p, paint);
        }

        private void drawSound(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.FILL);
            Path p = new Path();
            p.moveTo(cx - s * 0.26f, cy - s * 0.10f);
            p.lineTo(cx - s * 0.10f, cy - s * 0.10f);
            p.lineTo(cx + s * 0.06f, cy - s * 0.26f);
            p.lineTo(cx + s * 0.06f, cy + s * 0.26f);
            p.lineTo(cx - s * 0.10f, cy + s * 0.10f);
            p.lineTo(cx - s * 0.26f, cy + s * 0.10f);
            p.close();
            canvas.drawPath(p, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.9f);
            canvas.drawArc(new RectF(cx + s * 0.04f, cy - s * 0.15f, cx + s * 0.22f, cy + s * 0.15f), -50f, 100f, false, paint);
        }

        private void drawSync(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawArc(new RectF(cx - s * 0.26f, cy - s * 0.26f, cx + s * 0.26f, cy + s * 0.26f), -40f, 130f, false, paint);
            canvas.drawArc(new RectF(cx - s * 0.26f, cy - s * 0.26f, cx + s * 0.26f, cy + s * 0.26f), 140f, 130f, false, paint);
        }

        private void drawAod(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRoundRect(new RectF(cx - s * 0.19f, cy - s * 0.31f, cx + s * 0.19f, cy + s * 0.31f), s * 0.06f, s * 0.06f, paint);
            canvas.drawCircle(cx, cy - s * 0.04f, s * 0.09f, paint);
        }

        private void drawDolby(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            canvas.drawRect(new RectF(cx - s * 0.28f, cy - s * 0.20f, cx - s * 0.04f, cy + s * 0.20f), paint);
            canvas.drawRect(new RectF(cx + s * 0.04f, cy - s * 0.20f, cx + s * 0.28f, cy + s * 0.20f), paint);
        }

        private void drawGridGeneric(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.95f);
            float r = s * 0.06f;
            canvas.drawRoundRect(new RectF(cx - s * 0.24f, cy - s * 0.24f, cx - s * 0.04f, cy - s * 0.04f), r, r, paint);
            canvas.drawRoundRect(new RectF(cx + s * 0.04f, cy - s * 0.24f, cx + s * 0.24f, cy - s * 0.04f), r, r, paint);
            canvas.drawRoundRect(new RectF(cx - s * 0.24f, cy + s * 0.04f, cx - s * 0.04f, cy + s * 0.24f), r, r, paint);
            canvas.drawRoundRect(new RectF(cx + s * 0.04f, cy + s * 0.04f, cx + s * 0.24f, cy + s * 0.24f), r, r, paint);
        }

        @Override
        public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }

        @Override
        public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); invalidateSelf(); }

        @Override
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
