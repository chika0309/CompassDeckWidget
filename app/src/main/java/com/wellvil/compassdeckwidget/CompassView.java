package com.wellvil.compassdeckwidget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

/**
 * アプリ画面用の本格コンパス盤 (カスタム View)。
 * センサー方位を受けて滑らかに回る。描画ロジックは CompassDrawer と同じ思想。
 */
public class CompassView extends View {

    private float azimuth = 0f;
    private boolean hasAzimuth = false;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public CompassView(Context context) {
        super(context);
    }

    public CompassView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setAzimuth(float deg) {
        this.azimuth = CompassState.normalize(deg);
        this.hasAzimuth = true;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        // 盤面デザインは CompassDrawer と共通のパレットを使う (v0.3.1)
        CompassDrawer.Palette pal =
                CompassDrawer.paletteFor(CompassState.getDialStyle(getContext()));
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f - 6f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pal.face);
        c.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(pal.ring);
        paint.setStrokeWidth(3f);
        c.drawCircle(cx, cy, r - 2f, paint);

        float rot = hasAzimuth ? -azimuth : 0f;
        c.save();
        c.rotate(rot, cx, cy);

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(pal.ticks);
        for (int deg = 0; deg < 360; deg += 15) {
            boolean major = deg % 45 == 0;
            float len = r * (major ? 0.16f : 0.09f);
            paint.setStrokeWidth(major ? 4f : 2f);
            double rad = Math.toRadians(deg - 90);
            float x1 = cx + (float) Math.cos(rad) * (r * 0.97f);
            float y1 = cy + (float) Math.sin(rad) * (r * 0.97f);
            float x2 = cx + (float) Math.cos(rad) * (r * 0.97f - len);
            float y2 = cy + (float) Math.sin(rad) * (r * 0.97f - len);
            c.drawLine(x1, y1, x2, y2, paint);
        }

        drawLabel(c, cx, cy, r, 0, "N", r * 0.20f, pal.northLabel, true);
        drawLabel(c, cx, cy, r, 90, "E", r * 0.17f, pal.cardinal, true);
        drawLabel(c, cx, cy, r, 180, "S", r * 0.17f, pal.cardinal, true);
        drawLabel(c, cx, cy, r, 270, "W", r * 0.17f, pal.cardinal, true);
        int[] interDeg = {45, 135, 225, 315};
        String[] interTxt = {"北東", "南東", "南西", "北西"};
        for (int i = 0; i < interDeg.length; i++) {
            drawLabel(c, cx, cy, r, interDeg[i], interTxt[i], r * 0.085f,
                    pal.inter, false);
        }

        Path needle = new Path();
        needle.moveTo(cx, cy - r * 0.55f);
        needle.lineTo(cx + r * 0.10f, cy);
        needle.lineTo(cx - r * 0.10f, cy);
        needle.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pal.northNeedle);
        c.drawPath(needle, paint);

        Path tail = new Path();
        tail.moveTo(cx, cy + r * 0.55f);
        tail.lineTo(cx + r * 0.10f, cy);
        tail.lineTo(cx - r * 0.10f, cy);
        tail.close();
        paint.setColor(pal.southNeedle);
        c.drawPath(tail, paint);

        c.restore();

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pal.center);
        c.drawCircle(cx, cy, 5f, paint);

        float mw = r * 0.07f;
        Path marker = new Path();
        marker.moveTo(cx - mw, 1f);
        marker.lineTo(cx + mw, 1f);
        marker.lineTo(cx, r * 0.075f + 1f);
        marker.close();
        paint.setColor(pal.marker);
        c.drawPath(marker, paint);
    }

    private void drawLabel(Canvas c, float cx, float cy, float r, int deg,
                           String text, float textSize, int color, boolean bold) {
        textPaint.setColor(color);
        textPaint.setTextSize(textSize);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(bold);
        double rad = Math.toRadians(deg - 90);
        float dist = r * 0.68f;
        float x = cx + (float) Math.cos(rad) * dist;
        float y = cy + (float) Math.sin(rad) * dist + textSize * 0.35f;
        c.drawText(text, x, y, textPaint);
    }
}
