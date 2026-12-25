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
 * v0.3.2: 盤面デザインは CompassDrawer と同じ3種 (ネイビー/クラシック/ミニマル)。
 * v0.3.3: 4種目「ローズ」(黒盤＋度数数字＋コンパスローズ) を追加。
 */
public class CompassView extends View {

    private float azimuth = 0f;
    private boolean hasAzimuth = false;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // クラシック (スタイル1) の色: CompassDrawer と共通
    private static final int CLASSIC_FACE = Color.rgb(246, 239, 222);
    private static final int CLASSIC_BRASS = Color.rgb(176, 141, 58);
    private static final int CLASSIC_INNER_RING = Color.rgb(120, 95, 45);
    private static final int CLASSIC_TICKS = Color.rgb(96, 74, 42);
    private static final int CLASSIC_CARDINAL = Color.rgb(74, 56, 32);
    private static final int CLASSIC_INTER = Color.rgb(122, 96, 58);
    private static final int CLASSIC_RED = Color.rgb(165, 40, 32);
    private static final int CLASSIC_SOUTH_FILL = Color.rgb(250, 246, 235);
    private static final int CLASSIC_OUTLINE = Color.rgb(96, 74, 42);

    // ミニマル (スタイル2) の色: CompassDrawer と共通
    private static final int MINIMAL_RING = Color.argb(140, 255, 255, 255);
    private static final int MINIMAL_TICKS = Color.argb(180, 255, 255, 255);
    private static final int MINIMAL_CARDINAL = Color.WHITE;
    private static final int MINIMAL_NORTH_LABEL = Color.rgb(255, 92, 72);
    private static final int MINIMAL_NORTH_NEEDLE = Color.rgb(230, 57, 47);
    private static final int MINIMAL_SOUTH_NEEDLE = Color.rgb(240, 240, 240);
    private static final int MINIMAL_CENTER = Color.WHITE;
    private static final int MINIMAL_MARKER = Color.rgb(255, 64, 48);

    // ローズ (スタイル3) の色: CompassDrawer と共通
    private static final int ROSE_FACE = Color.rgb(16, 16, 18);
    private static final int ROSE_RING = Color.rgb(150, 155, 160);
    private static final int ROSE_TICKS = Color.WHITE;
    private static final int ROSE_NUMBERS = Color.WHITE;
    private static final int ROSE_GREEN = Color.rgb(0, 199, 150);
    private static final int ROSE_INTER = Color.WHITE;
    private static final int ROSE_LIGHT = Color.rgb(240, 240, 240);
    private static final int ROSE_DARK = Color.rgb(120, 120, 120);
    private static final int ROSE_NEEDLE_NORTH = Color.rgb(220, 50, 40);
    private static final int ROSE_NEEDLE_SOUTH = Color.rgb(205, 205, 205);
    private static final int ROSE_CENTER = Color.rgb(30, 30, 34);
    private static final int ROSE_MARKER = Color.rgb(255, 64, 48);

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
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f - 6f;

        int style = CompassState.getDialStyle(getContext());
        switch (style) {
            case 1:
                drawClassic(c, cx, cy, r);
                break;
            case 2:
                drawMinimal(c, cx, cy, r);
                break;
            case 3:
                drawRose(c, cx, cy, r);
                break;
            default:
                drawNavy(c, cx, cy, r);
                break;
        }
    }

    /** スタイル0 ネイビー: 従来の盤面 (v0.3.1 までと同一の描画)。 */
    private void drawNavy(Canvas c, float cx, float cy, float r) {
        CompassDrawer.Palette pal = CompassDrawer.paletteFor(0);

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

        drawMarker(c, cx, r, pal.marker);
    }

    /** スタイル1 クラシック: アンティーク真鍮コンパス。 */
    private void drawClassic(Canvas c, float cx, float cy, float r) {
        // 盤面 (クリーム色)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CLASSIC_FACE);
        c.drawCircle(cx, cy, r, paint);
        // 外周: 真鍮の太いリング
        float ringW = r * 0.07f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(CLASSIC_BRASS);
        paint.setStrokeWidth(ringW);
        c.drawCircle(cx, cy, r - ringW / 2f, paint);
        // 内側: 細いリング
        paint.setColor(CLASSIC_INNER_RING);
        paint.setStrokeWidth(2f);
        c.drawCircle(cx, cy, r * 0.88f, paint);

        float rot = hasAzimuth ? -azimuth : 0f;
        c.save();
        c.rotate(rot, cx, cy);

        // 目盛り (茶色、内側リングの内側から引く)
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(CLASSIC_TICKS);
        for (int deg = 0; deg < 360; deg += 15) {
            boolean major = deg % 45 == 0;
            float len = r * (major ? 0.11f : 0.06f);
            paint.setStrokeWidth(major ? 4f : 2f);
            double rad = Math.toRadians(deg - 90);
            float x1 = cx + (float) Math.cos(rad) * (r * 0.86f);
            float y1 = cy + (float) Math.sin(rad) * (r * 0.86f);
            float x2 = cx + (float) Math.cos(rad) * (r * 0.86f - len);
            float y2 = cy + (float) Math.sin(rad) * (r * 0.86f - len);
            c.drawLine(x1, y1, x2, y2, paint);
        }

        drawLabel(c, cx, cy, r, 0, "N", r * 0.20f, CLASSIC_RED, true);
        drawLabel(c, cx, cy, r, 90, "E", r * 0.17f, CLASSIC_CARDINAL, true);
        drawLabel(c, cx, cy, r, 180, "S", r * 0.17f, CLASSIC_CARDINAL, true);
        drawLabel(c, cx, cy, r, 270, "W", r * 0.17f, CLASSIC_CARDINAL, true);
        int[] interDeg = {45, 135, 225, 315};
        String[] interTxt = {"北東", "南東", "南西", "北西"};
        for (int i = 0; i < interDeg.length; i++) {
            drawLabel(c, cx, cy, r, interDeg[i], interTxt[i], r * 0.085f,
                    CLASSIC_INTER, false);
        }

        // 北方向の針 (深紅)
        Path needle = new Path();
        needle.moveTo(cx, cy - r * 0.55f);
        needle.lineTo(cx + r * 0.10f, cy);
        needle.lineTo(cx - r * 0.10f, cy);
        needle.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CLASSIC_RED);
        c.drawPath(needle, paint);
        // 南方向の針 (クリーム白の塗り＋茶色の細い輪郭)
        Path tail = new Path();
        tail.moveTo(cx, cy + r * 0.55f);
        tail.lineTo(cx + r * 0.10f, cy);
        tail.lineTo(cx - r * 0.10f, cy);
        tail.close();
        paint.setColor(CLASSIC_SOUTH_FILL);
        c.drawPath(tail, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(CLASSIC_OUTLINE);
        paint.setStrokeWidth(2f);
        c.drawPath(tail, paint);

        c.restore();

        // 中心 (真鍮の塗り＋茶色の輪郭)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CLASSIC_BRASS);
        c.drawCircle(cx, cy, 6f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(CLASSIC_OUTLINE);
        paint.setStrokeWidth(2f);
        c.drawCircle(cx, cy, 6f, paint);

        drawMarker(c, cx, r, CLASSIC_RED);
    }

    /** スタイル2 ミニマル: 盤面なし、リングと針だけ。 */
    private void drawMinimal(Canvas c, float cx, float cy, float r) {
        // 盤面の塗りは無し。外周は白の半透明・細いリングのみ
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(MINIMAL_RING);
        paint.setStrokeWidth(2f);
        c.drawCircle(cx, cy, r - 1f, paint);

        float rot = hasAzimuth ? -azimuth : 0f;
        c.save();
        c.rotate(rot, cx, cy);

        // 目盛りは45°ごとの短いものだけ
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(MINIMAL_TICKS);
        paint.setStrokeWidth(2.5f);
        for (int deg = 0; deg < 360; deg += 45) {
            float len = r * 0.10f;
            double rad = Math.toRadians(deg - 90);
            float x1 = cx + (float) Math.cos(rad) * (r * 0.95f);
            float y1 = cy + (float) Math.sin(rad) * (r * 0.95f);
            float x2 = cx + (float) Math.cos(rad) * (r * 0.95f - len);
            float y2 = cy + (float) Math.sin(rad) * (r * 0.95f - len);
            c.drawLine(x1, y1, x2, y2, paint);
        }

        // 方位文字は N/E/S/W のみ
        drawLabel(c, cx, cy, r, 0, "N", r * 0.20f, MINIMAL_NORTH_LABEL, true);
        drawLabel(c, cx, cy, r, 90, "E", r * 0.17f, MINIMAL_CARDINAL, true);
        drawLabel(c, cx, cy, r, 180, "S", r * 0.17f, MINIMAL_CARDINAL, true);
        drawLabel(c, cx, cy, r, 270, "W", r * 0.17f, MINIMAL_CARDINAL, true);

        // 針は細長い菱形: 北半分は赤、南半分は白
        Path needle = new Path();
        needle.moveTo(cx, cy - r * 0.62f);
        needle.lineTo(cx + r * 0.055f, cy);
        needle.lineTo(cx - r * 0.055f, cy);
        needle.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MINIMAL_NORTH_NEEDLE);
        c.drawPath(needle, paint);
        Path tail = new Path();
        tail.moveTo(cx, cy + r * 0.62f);
        tail.lineTo(cx + r * 0.055f, cy);
        tail.lineTo(cx - r * 0.055f, cy);
        tail.close();
        paint.setColor(MINIMAL_SOUTH_NEEDLE);
        c.drawPath(tail, paint);

        c.restore();

        // 中心は小さい白点
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MINIMAL_CENTER);
        c.drawCircle(cx, cy, 4f, paint);

        drawMarker(c, cx, r, MINIMAL_MARKER);
    }

    /** スタイル3 ローズ: 黒盤のポケットコンパス＋コンパスローズ。 */
    private void drawRose(Canvas c, float cx, float cy, float r) {
        // 盤面 (黒)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ROSE_FACE);
        c.drawCircle(cx, cy, r, paint);
        // 外周: 銀灰色の細いリング
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(ROSE_RING);
        paint.setStrokeWidth(3f);
        c.drawCircle(cx, cy, r - 2f, paint);

        float rot = hasAzimuth ? -azimuth : 0f;
        c.save();
        c.rotate(rot, cx, cy);

        // 目盛り (15°ごと、45°ごと長く、白)
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(ROSE_TICKS);
        for (int deg = 0; deg < 360; deg += 15) {
            boolean major = deg % 45 == 0;
            float len = r * (major ? 0.08f : 0.05f);
            paint.setStrokeWidth(major ? 4f : 2f);
            double rad = Math.toRadians(deg - 90);
            float x1 = cx + (float) Math.cos(rad) * (r * 0.98f);
            float y1 = cy + (float) Math.sin(rad) * (r * 0.98f);
            float x2 = cx + (float) Math.cos(rad) * (r * 0.98f - len);
            float y2 = cy + (float) Math.sin(rad) * (r * 0.98f - len);
            c.drawLine(x1, y1, x2, y2, paint);
        }

        // 度数の数字 (30°ごと、盤面に印刷されている扱いで一緒に回転する)
        for (int deg = 0; deg < 360; deg += 30) {
            drawDegreeNumber(c, cx, cy, r, deg, String.valueOf(deg), r * 0.14f);
        }

        // コンパスローズ (針の下に8方向の星型)
        for (int i = 0; i < 8; i++) {
            int deg = i * 45;
            boolean cardinal = deg % 90 == 0;
            drawRoseSpike(c, cx, cy, r, deg, cardinal ? r * 0.58f : r * 0.44f);
        }

        // 方位文字: N/E/S/W は緑で大きく、間は NE/SE/SW/NW を白で小さく
        drawLabel(c, cx, cy, r, 0, "N", r * 0.20f, ROSE_GREEN, true);
        drawLabel(c, cx, cy, r, 90, "E", r * 0.17f, ROSE_GREEN, true);
        drawLabel(c, cx, cy, r, 180, "S", r * 0.17f, ROSE_GREEN, true);
        drawLabel(c, cx, cy, r, 270, "W", r * 0.17f, ROSE_GREEN, true);
        int[] interDeg = {45, 135, 225, 315};
        String[] interTxt = {"NE", "SE", "SW", "NW"};
        for (int i = 0; i < interDeg.length; i++) {
            drawLabel(c, cx, cy, r, interDeg[i], interTxt[i], r * 0.085f,
                    ROSE_INTER, false);
        }

        // 針は細め: 北半分は赤、南半分は明るい灰色
        Path needle = new Path();
        needle.moveTo(cx, cy - r * 0.55f);
        needle.lineTo(cx + r * 0.06f, cy);
        needle.lineTo(cx - r * 0.06f, cy);
        needle.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ROSE_NEEDLE_NORTH);
        c.drawPath(needle, paint);
        Path tail = new Path();
        tail.moveTo(cx, cy + r * 0.55f);
        tail.lineTo(cx + r * 0.06f, cy);
        tail.lineTo(cx - r * 0.06f, cy);
        tail.close();
        paint.setColor(ROSE_NEEDLE_SOUTH);
        c.drawPath(tail, paint);

        c.restore();

        // 中心は濃い色のキャップ＋灰色の輪
        float capR = r * 0.07f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ROSE_CENTER);
        c.drawCircle(cx, cy, capR, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(ROSE_RING);
        paint.setStrokeWidth(2f);
        c.drawCircle(cx, cy, capR, paint);

        drawMarker(c, cx, r, ROSE_MARKER);
    }

    /**
     * コンパスローズの spike を1本描く。
     * 中心から先端へ伸びる細長い三角形を軸で2分割し、
     * 反時計回り側を白、時計回り側を灰色で塗る (古典的なローズの陰影)。
     */
    private void drawRoseSpike(Canvas c, float cx, float cy, float r, int deg, float len) {
        double rad = Math.toRadians(deg - 90);
        float ux = (float) Math.cos(rad);
        float uy = (float) Math.sin(rad);
        // 軸に直交する単位ベクトル
        float vx = -uy;
        float vy = ux;
        float halfW = r * 0.08f;
        float tipX = cx + ux * len;
        float tipY = cy + uy * len;

        paint.setStyle(Paint.Style.FILL);

        // 反時計回り側 (白)
        Path light = new Path();
        light.moveTo(cx, cy);
        light.lineTo(tipX, tipY);
        light.lineTo(cx - vx * halfW, cy - vy * halfW);
        light.close();
        paint.setColor(ROSE_LIGHT);
        c.drawPath(light, paint);
        // 時計回り側 (灰色)
        Path dark = new Path();
        dark.moveTo(cx, cy);
        dark.lineTo(tipX, tipY);
        dark.lineTo(cx + vx * halfW, cy + vy * halfW);
        dark.close();
        paint.setColor(ROSE_DARK);
        c.drawPath(dark, paint);
    }

    /**
     * 外周の度数数字を1つ描く。数字は放射状に (外向きを上にして) 配置し、
     * 盤面の回転と一緒に回る。
     */
    private void drawDegreeNumber(Canvas c, float cx, float cy, float r, int deg,
                                  String text, float textSize) {
        textPaint.setColor(ROSE_NUMBERS);
        textPaint.setTextSize(textSize);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(false);
        double rad = Math.toRadians(deg - 90);
        float dist = r * 0.84f;
        float x = cx + (float) Math.cos(rad) * dist;
        float y = cy + (float) Math.sin(rad) * dist;
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.drawText(text, 0, textSize * 0.35f, textPaint);
        c.restore();
    }

    /** 上部中央の固定マーカー (現在方位の読み取り位置)。全パターン共通の形。 */
    private void drawMarker(Canvas c, float cx, float r, int color) {
        float mw = r * 0.07f;
        Path marker = new Path();
        marker.moveTo(cx - mw, 1f);
        marker.lineTo(cx + mw, 1f);
        marker.lineTo(cx, r * 0.075f + 1f);
        marker.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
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
