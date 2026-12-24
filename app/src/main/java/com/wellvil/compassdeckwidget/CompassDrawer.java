package com.wellvil.compassdeckwidget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * コンパス盤の Bitmap 描画 (ウィジェット用)。
 * 盤面を現在方位ぶん回転させ、上部中央に固定の赤いマーカーを置く。
 * v0.3.1: 盤面デザインを3パターン (ネイビー/ライト/モノクロ) から選べるようにした。
 * 切り替わるのは色だけで、目盛り・文字配置・針の形などのジオメトリは共通。
 */
public final class CompassDrawer {

    private CompassDrawer() {}

    /** 盤面のパレット。CompassView (アプリ画面) とも共有する。 */
    public static final class Palette {
        public final int face;        // 盤面
        public final int ring;        // 外周リング
        public final int ticks;       // 目盛り
        public final int cardinal;    // E/S/W 文字
        public final int inter;       // 北東などの小文字
        public final int northLabel;  // N 文字 (全パターンで赤系)
        public final int northNeedle; // 北針
        public final int southNeedle; // 南針
        public final int center;      // 中心点
        public final int marker;      // 上部の固定マーカー

        Palette(int face, int ring, int ticks, int cardinal, int inter,
                int northLabel, int northNeedle, int southNeedle, int center, int marker) {
            this.face = face;
            this.ring = ring;
            this.ticks = ticks;
            this.cardinal = cardinal;
            this.inter = inter;
            this.northLabel = northLabel;
            this.northNeedle = northNeedle;
            this.southNeedle = southNeedle;
            this.center = center;
            this.marker = marker;
        }
    }

    public static Palette paletteFor(int style) {
        switch (style) {
            case 1: // ライト: 明るい盤面に濃色の文字
                return new Palette(
                        Color.rgb(242, 245, 247),
                        Color.rgb(90, 120, 145),
                        Color.rgb(30, 50, 70),
                        Color.rgb(30, 50, 70),
                        Color.rgb(90, 110, 130),
                        Color.rgb(212, 58, 47),
                        Color.rgb(212, 58, 47),
                        Color.rgb(140, 160, 180),
                        Color.rgb(30, 50, 70),
                        Color.rgb(255, 64, 48));
            case 2: // モノクロ: 黒盤に白と灰色、北だけ赤
                return new Palette(
                        Color.rgb(17, 17, 17),
                        Color.rgb(160, 160, 160),
                        Color.WHITE,
                        Color.WHITE,
                        Color.rgb(170, 170, 170),
                        Color.rgb(255, 92, 72),
                        Color.rgb(212, 58, 47),
                        Color.rgb(150, 150, 150),
                        Color.WHITE,
                        Color.rgb(255, 64, 48));
            default: // 0 ネイビー: 従来の盤面
                return new Palette(
                        Color.rgb(23, 50, 74),
                        Color.rgb(120, 165, 205),
                        Color.rgb(207, 227, 245),
                        Color.WHITE,
                        Color.rgb(180, 205, 230),
                        Color.rgb(255, 92, 72),
                        Color.rgb(212, 58, 47),
                        Color.rgb(120, 145, 170),
                        Color.WHITE,
                        Color.rgb(255, 64, 48));
        }
    }

    /**
     * @param sizePx 正方形の一辺
     * @param bearingDeg 現在方位 (0-360)。-1 の時は未取得として北を上に描く
     * @param style 盤面デザイン (CompassState の dial_style)
     */
    public static Bitmap drawDial(int sizePx, float bearingDeg, int style) {
        Palette pal = paletteFor(style);
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float cx = sizePx / 2f;
        float cy = sizePx / 2f;
        float r = sizePx / 2f - sizePx * 0.02f;

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 盤面
        p.setStyle(Paint.Style.FILL);
        p.setColor(pal.face);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(pal.ring);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.012f));
        c.drawCircle(cx, cy, r - p.getStrokeWidth(), p);

        float rot = bearingDeg >= 0 ? -CompassState.normalize(bearingDeg) : 0f;
        c.save();
        c.rotate(rot, cx, cy);

        // 目盛り (15°ごと、45°ごと長く)
        p.setStyle(Paint.Style.STROKE);
        p.setColor(pal.ticks);
        for (int deg = 0; deg < 360; deg += 15) {
            boolean major = deg % 45 == 0;
            float len = r * (major ? 0.16f : 0.09f);
            p.setStrokeWidth(major ? Math.max(2.5f, sizePx * 0.014f) : Math.max(1.5f, sizePx * 0.008f));
            double rad = Math.toRadians(deg - 90);
            float x1 = cx + (float) Math.cos(rad) * (r * 0.97f);
            float y1 = cy + (float) Math.sin(rad) * (r * 0.97f);
            float x2 = cx + (float) Math.cos(rad) * (r * 0.97f - len);
            float y2 = cy + (float) Math.sin(rad) * (r * 0.97f - len);
            c.drawLine(x1, y1, x2, y2, p);
        }

        // 方位文字: N/E/S/W は大きく、北東などは小さく
        drawLabel(c, cx, cy, r, 0, "N", sizePx * 0.20f, pal.northLabel, true);
        drawLabel(c, cx, cy, r, 90, "E", sizePx * 0.17f, pal.cardinal, true);
        drawLabel(c, cx, cy, r, 180, "S", sizePx * 0.17f, pal.cardinal, true);
        drawLabel(c, cx, cy, r, 270, "W", sizePx * 0.17f, pal.cardinal, true);
        int[] interDeg = {45, 135, 225, 315};
        String[] interTxt = {"北東", "南東", "南西", "北西"};
        for (int i = 0; i < interDeg.length; i++) {
            drawLabel(c, cx, cy, r, interDeg[i], interTxt[i], sizePx * 0.085f,
                    pal.inter, false);
        }

        // 北方向の針 (赤)
        Path needle = new Path();
        needle.moveTo(cx, cy - r * 0.55f);
        needle.lineTo(cx + r * 0.10f, cy);
        needle.lineTo(cx - r * 0.10f, cy);
        needle.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(pal.northNeedle);
        c.drawPath(needle, p);
        // 南方向の針 (グレー)
        Path tail = new Path();
        tail.moveTo(cx, cy + r * 0.55f);
        tail.lineTo(cx + r * 0.10f, cy);
        tail.lineTo(cx - r * 0.10f, cy);
        tail.close();
        p.setColor(pal.southNeedle);
        c.drawPath(tail, p);

        c.restore();

        // 中心
        p.setStyle(Paint.Style.FILL);
        p.setColor(pal.center);
        c.drawCircle(cx, cy, Math.max(3f, sizePx * 0.025f), p);

        // 上部に固定の赤マーカー (現在方位の読み取り位置)
        float mw = sizePx * 0.07f;
        Path marker = new Path();
        marker.moveTo(cx - mw, sizePx * 0.005f);
        marker.lineTo(cx + mw, sizePx * 0.005f);
        marker.lineTo(cx, sizePx * 0.075f);
        marker.close();
        p.setColor(pal.marker);
        c.drawPath(marker, p);

        return bmp;
    }

    private static void drawLabel(Canvas c, float cx, float cy, float r, int deg,
                                  String text, float textSize, int color, boolean bold) {
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(color);
        tp.setTextSize(textSize);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setFakeBoldText(bold);
        double rad = Math.toRadians(deg - 90);
        float dist = r * 0.68f;
        float x = cx + (float) Math.cos(rad) * dist;
        float y = cy + (float) Math.sin(rad) * dist + textSize * 0.35f;
        c.drawText(text, x, y, tp);
    }
}
