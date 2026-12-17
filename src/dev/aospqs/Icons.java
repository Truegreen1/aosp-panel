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
 * Lightweight Canvas-drawn Material-style vector icons.
 * Zero external drawable dependencies.
 */
final class Icons {
    static final int SUN           = 1;
    static final int AUTO_BRIGHT   = 2;
    static final int SETTINGS      = 3;
    static final int POWER         = 4;
    static final int PLAY          = 5;
    static final int PAUSE         = 6;
    static final int PREV          = 7;
    static final int NEXT          = 8;
    static final int MUSIC_NOTE    = 9;
    static final int EDIT          = 10;
    static final int PLUS          = 11;
    static final int CLOSE         = 12;
    static final int CHECK         = 13;
    static final int LEFT          = 14;
    static final int RIGHT         = 15;

    private Icons() {}

    static Drawable make(Context c, int kind, int color, int sizeDp) {
        return new VectorIcon(kind, color, Theme.dp(c, sizeDp));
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
            float stroke = s * 0.08f;
            paint.setColor(color);

            switch (kind) {
                case SUN:
                    drawSun(canvas, cx, cy, s, stroke);
                    break;
                case AUTO_BRIGHT:
                    drawAutoBrightness(canvas, cx, cy, s, stroke);
                    break;
                case SETTINGS:
                    drawSettings(canvas, cx, cy, s, stroke);
                    break;
                case POWER:
                    drawPower(canvas, cx, cy, s, stroke);
                    break;
                case PLAY:
                    drawPlay(canvas, cx, cy, s);
                    break;
                case PAUSE:
                    drawPause(canvas, cx, cy, s);
                    break;
                case PREV:
                    drawSkip(canvas, cx, cy, s, true);
                    break;
                case NEXT:
                    drawSkip(canvas, cx, cy, s, false);
                    break;
                case MUSIC_NOTE:
                    drawMusicNote(canvas, cx, cy, s);
                    break;
                case EDIT:
                    drawEdit(canvas, cx, cy, s, stroke);
                    break;
                case PLUS:
                    drawPlus(canvas, cx, cy, s, stroke);
                    break;
                case CLOSE:
                    drawClose(canvas, cx, cy, s, stroke);
                    break;
                case CHECK:
                    drawCheck(canvas, cx, cy, s, stroke);
                    break;
                case LEFT:
                    drawChevron(canvas, cx, cy, s, stroke, true);
                    break;
                case RIGHT:
                    drawChevron(canvas, cx, cy, s, stroke, false);
                    break;
                default:
                    break;
            }
            canvas.restore();
        }

        private void drawSun(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, s * 0.21f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                float r1 = s * 0.30f;
                float r2 = s * 0.42f;
                canvas.drawLine(
                    cx + (float) Math.cos(a) * r1,
                    cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2,
                    cy + (float) Math.sin(a) * r2,
                    paint
                );
            }
        }

        private void drawAutoBrightness(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 0.9f);
            canvas.drawCircle(cx, cy, s * 0.30f, paint);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                float r1 = s * 0.37f;
                float r2 = s * 0.45f;
                canvas.drawLine(
                    cx + (float) Math.cos(a) * r1,
                    cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2,
                    cy + (float) Math.sin(a) * r2,
                    paint
                );
            }
            Path aPath = new Path();
            aPath.moveTo(cx - s * 0.12f, cy + s * 0.14f);
            aPath.lineTo(cx, cy - s * 0.14f);
            aPath.lineTo(cx + s * 0.12f, cy + s * 0.14f);
            canvas.drawPath(aPath, paint);
            canvas.drawLine(cx - s * 0.08f, cy + s * 0.04f, cx + s * 0.08f, cy + s * 0.04f, paint);
        }

        private void drawSettings(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.15f);
            canvas.drawCircle(cx, cy, s * 0.24f, paint);
            paint.setStrokeWidth(stroke * 1.45f);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                float r1 = s * 0.31f;
                float r2 = s * 0.40f;
                canvas.drawLine(
                    cx + (float) Math.cos(a) * r1,
                    cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2,
                    cy + (float) Math.sin(a) * r2,
                    paint
                );
            }
            paint.setStrokeWidth(stroke * 0.85f);
            canvas.drawCircle(cx, cy, s * 0.11f, paint);
        }

        private void drawPower(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.05f);
            RectF oval = new RectF(cx - s * 0.29f, cy - s * 0.26f, cx + s * 0.29f, cy + s * 0.32f);
            canvas.drawArc(oval, -52f, 284f, false, paint);
            canvas.drawLine(cx, cy - s * 0.37f, cx, cy - s * 0.03f, paint);
        }

        private void drawPlay(Canvas canvas, float cx, float cy, float s) {
            paint.setStyle(Paint.Style.FILL);
            Path p = new Path();
            p.moveTo(cx - s * 0.18f, cy - s * 0.28f);
            p.lineTo(cx + s * 0.28f, cy);
            p.lineTo(cx - s * 0.18f, cy + s * 0.28f);
            p.close();
            canvas.drawPath(p, paint);
        }

        private void drawPause(Canvas canvas, float cx, float cy, float s) {
            paint.setStyle(Paint.Style.FILL);
            float r = s * 0.05f;
            canvas.drawRoundRect(new RectF(cx - s * 0.24f, cy - s * 0.28f, cx - s * 0.07f, cy + s * 0.28f), r, r, paint);
            canvas.drawRoundRect(new RectF(cx + s * 0.07f, cy - s * 0.28f, cx + s * 0.24f, cy + s * 0.28f), r, r, paint);
        }

        private void drawSkip(Canvas canvas, float cx, float cy, float s, boolean prev) {
            paint.setStyle(Paint.Style.FILL);
            canvas.save();
            if (prev) canvas.scale(-1f, 1f, cx, cy);
            Path p = new Path();
            p.moveTo(cx - s * 0.26f, cy - s * 0.24f);
            p.lineTo(cx + s * 0.10f, cy);
            p.lineTo(cx - s * 0.26f, cy + s * 0.24f);
            p.close();
            canvas.drawPath(p, paint);
            float r = s * 0.04f;
            canvas.drawRoundRect(new RectF(cx + s * 0.14f, cy - s * 0.24f, cx + s * 0.26f, cy + s * 0.24f), r, r, paint);
            canvas.restore();
        }

        private void drawMusicNote(Canvas canvas, float cx, float cy, float s) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx - s * 0.12f, cy + s * 0.19f, s * 0.14f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(s * 0.095f);
            canvas.drawLine(cx + s * 0.01f, cy + s * 0.18f, cx + s * 0.01f, cy - s * 0.28f, paint);
            canvas.drawLine(cx + s * 0.01f, cy - s * 0.28f, cx + s * 0.26f, cy - s * 0.20f, paint);
        }

        private void drawEdit(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.0f);
            Path p = new Path();
            p.moveTo(cx - s * 0.28f, cy + s * 0.28f);
            p.lineTo(cx - s * 0.22f, cy + s * 0.06f);
            p.lineTo(cx + s * 0.14f, cy - s * 0.30f);
            p.lineTo(cx + s * 0.30f, cy - s * 0.14f);
            p.lineTo(cx - s * 0.06f, cy + s * 0.22f);
            p.close();
            canvas.drawPath(p, paint);
            canvas.drawLine(cx + s * 0.05f, cy - s * 0.21f, cx + s * 0.21f, cy - s * 0.05f, paint);
        }

        private void drawPlus(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.2f);
            canvas.drawLine(cx - s * 0.28f, cy, cx + s * 0.28f, cy, paint);
            canvas.drawLine(cx, cy - s * 0.28f, cx, cy + s * 0.28f, paint);
        }

        private void drawClose(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.2f);
            canvas.drawLine(cx - s * 0.24f, cy - s * 0.24f, cx + s * 0.24f, cy + s * 0.24f, paint);
            canvas.drawLine(cx + s * 0.24f, cy - s * 0.24f, cx - s * 0.24f, cy + s * 0.24f, paint);
        }

        private void drawCheck(Canvas canvas, float cx, float cy, float s, float stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.25f);
            Path p = new Path();
            p.moveTo(cx - s * 0.28f, cy + s * 0.02f);
            p.lineTo(cx - s * 0.08f, cy + s * 0.24f);
            p.lineTo(cx + s * 0.30f, cy - s * 0.20f);
            canvas.drawPath(p, paint);
        }

        private void drawChevron(Canvas canvas, float cx, float cy, float s, float stroke, boolean left) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke * 1.2f);
            Path p = new Path();
            if (left) {
                p.moveTo(cx + s * 0.14f, cy - s * 0.26f);
                p.lineTo(cx - s * 0.14f, cy);
                p.lineTo(cx + s * 0.14f, cy + s * 0.26f);
            } else {
                p.moveTo(cx - s * 0.14f, cy - s * 0.26f);
                p.lineTo(cx + s * 0.14f, cy);
                p.lineTo(cx - s * 0.14f, cy + s * 0.26f);
            }
            canvas.drawPath(p, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
