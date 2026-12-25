package com.wellvil.compassdeckwidget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * コンパス盤の Bitmap 描画 (ウィジェット用)。
 * 盤面を現在方位ぶん回転させ、上部中央に固定の赤いマーカーを置く。
 * v0.3.1: 盤面デザインを3パターンから選べるようにした (当初は色違いのみ)。
 * v0.3.2: スタイル1・2を色違いではなくデザイン自体が異なる盤面に作り直した。
 *   0 ネイビー   : 従来の盤面 (濃紺の塗り＋白系の目盛り・文字＋三角形の針)
 *   1 クラシック : アンティーク真鍮コンパス (クリーム色の盤面＋真鍮の二重リング
 *                  ＋茶系の目盛り・文字＋輪郭付きの南針)
 *   2 ミニマル   : 盤面の塗りなし。細いリングと45°ごとの目盛りだけ、
 *                  方位文字は N/E/S/W のみ、針は細長い菱形
 * v0.3.3: スタイル3「ローズ」を追加。実物のポケットコンパスがモチーフ。
 *   3 ローズ     : 黒盤＋外周の度数数字 (30°ごと) ＋緑の方位文字 (N/E/S/W、
 *                  間は NE/SE/SW/NW) ＋中央のコンパスローズ (8方向の星型、
 *                  白/灰の2トーン) ＋細めの針
 * 回転の仕組みと方位文字の配置計算は全パターン共通。
 */
public final class CompassDrawer {

    private CompassDrawer() {}

    /** ネイビー盤面のパレット。CompassView (アプリ画面) とも共有する。 */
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

    /** ネイビー (スタイル0) のパレット。クラシック/ミニマルは描画分岐側で色を持つ。 */
    public static Palette paletteFor(int style) {
        // 0 ネイビー: 従来の盤面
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

    // ---- クラシック (スタイル1) の色 ----
    private static final int CLASSIC_FACE = Color.rgb(246, 239, 222);
    private static final int CLASSIC_BRASS = Color.rgb(176, 141, 58);
    private static final int CLASSIC_INNER_RING = Color.rgb(120, 95, 45);
    private static final int CLASSIC_TICKS = Color.rgb(96, 74, 42);
    private static final int CLASSIC_CARDINAL = Color.rgb(74, 56, 32);
    private static final int CLASSIC_INTER = Color.rgb(122, 96, 58);
    private static final int CLASSIC_RED = Color.rgb(165, 40, 32);
    private static final int CLASSIC_SOUTH_FILL = Color.rgb(250, 246, 235);
    private static final int CLASSIC_OUTLINE = Color.rgb(96, 74, 42);

    // ---- ミニマル (スタイル2) の色 ----
    private static final int MINIMAL_RING = Color.argb(140, 255, 255, 255);
    private static final int MINIMAL_TICKS = Color.argb(180, 255, 255, 255);
    private static final int MINIMAL_CARDINAL = Color.WHITE;
    private static final int MINIMAL_NORTH_LABEL = Color.rgb(255, 92, 72);
    private static final int MINIMAL_NORTH_NEEDLE = Color.rgb(230, 57, 47);
    private static final int MINIMAL_SOUTH_NEEDLE = Color.rgb(240, 240, 240);
    private static final int MINIMAL_CENTER = Color.WHITE;
    private static final int MINIMAL_MARKER = Color.rgb(255, 64, 48);

    // ---- ローズ (スタイル3) の色 ----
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

    /**
     * @param sizePx 正方形の一辺
     * @param bearingDeg 現在方位 (0-360)。-1 の時は未取得として北を上に描く
     * @param style 盤面デザイン (CompassState の dial_style)
     */
    public static Bitmap drawDial(int sizePx, float bearingDeg, int style) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float cx = sizePx / 2f;
        float cy = sizePx / 2f;
        float r = sizePx / 2f - sizePx * 0.02f;

        switch (style) {
            case 1:
                drawClassic(c, cx, cy, r, sizePx, bearingDeg);
                break;
            case 2:
                drawMinimal(c, cx, cy, r, sizePx, bearingDeg);
                break;
            case 3:
                drawRose(c, cx, cy, r, sizePx, bearingDeg);
                break;
            default:
                drawNavy(c, cx, cy, r, sizePx, bearingDeg);
                break;
        }
        return bmp;
    }

    /** スタイル0 ネイビー: 従来の盤面 (v0.3.1 までと同一の描画)。 */
    private static void drawNavy(Canvas c, float cx, float cy, float r, int sizePx, float bearingDeg) {
        Palette pal = paletteFor(0);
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
        drawMarker(c, cx, sizePx, pal.marker);
    }

    /** スタイル1 クラシック: アンティーク真鍮コンパス。 */
    private static void drawClassic(Canvas c, float cx, float cy, float r, int sizePx, float bearingDeg) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 盤面 (クリーム色)
        p.setStyle(Paint.Style.FILL);
        p.setColor(CLASSIC_FACE);
        c.drawCircle(cx, cy, r, p);
        // 外周: 真鍮の太いリング
        float ringW = sizePx * 0.035f;
        p.setStyle(Paint.Style.STROKE);
        p.setColor(CLASSIC_BRASS);
        p.setStrokeWidth(ringW);
        c.drawCircle(cx, cy, r - ringW / 2f, p);
        // 内側: 細いリング
        p.setColor(CLASSIC_INNER_RING);
        p.setStrokeWidth(Math.max(1.5f, sizePx * 0.006f));
        c.drawCircle(cx, cy, r * 0.88f, p);

        float rot = bearingDeg >= 0 ? -CompassState.normalize(bearingDeg) : 0f;
        c.save();
        c.rotate(rot, cx, cy);

        // 目盛り (茶色、内側リングの内側から引く)
        p.setStyle(Paint.Style.STROKE);
        p.setColor(CLASSIC_TICKS);
        for (int deg = 0; deg < 360; deg += 15) {
            boolean major = deg % 45 == 0;
            float len = r * (major ? 0.11f : 0.06f);
            p.setStrokeWidth(major ? Math.max(2.5f, sizePx * 0.014f) : Math.max(1.5f, sizePx * 0.008f));
            double rad = Math.toRadians(deg - 90);
            float x1 = cx + (float) Math.cos(rad) * (r * 0.86f);
            float y1 = cy + (float) Math.sin(rad) * (r * 0.86f);
            float x2 = cx + (float) Math.cos(rad) * (r * 0.86f - len);
            float y2 = cy + (float) Math.sin(rad) * (r * 0.86f - len);
            c.drawLine(x1, y1, x2, y2, p);
        }

        // 方位文字: N は深紅、E/S/W は濃茶、北東などは薄い茶
        drawLabel(c, cx, cy, r, 0, "N", sizePx * 0.20f, CLASSIC_RED, true);
        drawLabel(c, cx, cy, r, 90, "E", sizePx * 0.17f, CLASSIC_CARDINAL, true);
        drawLabel(c, cx, cy, r, 180, "S", sizePx * 0.17f, CLASSIC_CARDINAL, true);
        drawLabel(c, cx, cy, r, 270, "W", sizePx * 0.17f, CLASSIC_CARDINAL, true);
        int[] interDeg = {45, 135, 225, 315};
        String[] interTxt = {"北東", "南東", "南西", "北西"};
        for (int i = 0; i < interDeg.length; i++) {
            drawLabel(c, cx, cy, r, interDeg[i], interTxt[i], sizePx * 0.085f,
                    CLASSIC_INTER, false);
        }

        // 北方向の針 (深紅)
        Path needle = new Path();
        needle.moveTo(cx, cy - r * 0.55f);
        needle.lineTo(cx + r * 0.10f, cy);
        needle.lineTo(cx - r * 0.10f, cy);
        needle.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(CLASSIC_RED);
        c.drawPath(needle, p);
        // 南方向の針 (クリーム白の塗り＋茶色の細い輪郭)
        Path tail = new Path();
        tail.moveTo(cx, cy + r * 0.55f);
        tail.lineTo(cx + r * 0.10f, cy);
        tail.lineTo(cx - r * 0.10f, cy);
        tail.close();
        p.setColor(CLASSIC_SOUTH_FILL);
        c.drawPath(tail, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(CLASSIC_OUTLINE);
        p.setStrokeWidth(Math.max(1.5f, sizePx * 0.006f));
        c.drawPath(tail, p);

        c.restore();

        // 中心 (真鍮の塗り＋茶色の輪郭)
        p.setStyle(Paint.Style.FILL);
        p.setColor(CLASSIC_BRASS);
        c.drawCircle(cx, cy, Math.max(3f, sizePx * 0.028f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(CLASSIC_OUTLINE);
        p.setStrokeWidth(Math.max(1.5f, sizePx * 0.006f));
        c.drawCircle(cx, cy, Math.max(3f, sizePx * 0.028f), p);

        // 上部に固定のマーカー (深紅)
        drawMarker(c, cx, sizePx, CLASSIC_RED);
    }

    /** スタイル2 ミニマル: 盤面なし、リングと針だけ。 */
    private static void drawMinimal(Canvas c, float cx, float cy, float r, int sizePx, float bearingDeg) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 盤面の塗りは無し。外周は白の半透明・細いリングのみ
        p.setStyle(Paint.Style.STROKE);
        p.setColor(MINIMAL_RING);
        float ringW = Math.max(1.5f, sizePx * 0.008f);
        p.setStrokeWidth(ringW);
        c.drawCircle(cx, cy, r - ringW / 2f, p);

        float rot = bearingDeg >= 0 ? -CompassState.normalize(bearingDeg) : 0f;
        c.save();
        c.rotate(rot, cx, cy);

        // 目盛りは45°ごとの短いものだけ
        p.setStyle(Paint.Style.STROKE);
        p.setColor(MINIMAL_TICKS);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.010f));
        for (int deg = 0; deg < 360; deg += 45) {
            float len = r * 0.10f;
            double rad = Math.toRadians(deg - 90);
            float x1 = cx + (float) Math.cos(rad) * (r * 0.95f);
            float y1 = cy + (float) Math.sin(rad) * (r * 0.95f);
            float x2 = cx + (float) Math.cos(rad) * (r * 0.95f - len);
            float y2 = cy + (float) Math.sin(rad) * (r * 0.95f - len);
            c.drawLine(x1, y1, x2, y2, p);
        }

        // 方位文字は N/E/S/W のみ
        drawLabel(c, cx, cy, r, 0, "N", sizePx * 0.20f, MINIMAL_NORTH_LABEL, true);
        drawLabel(c, cx, cy, r, 90, "E", sizePx * 0.17f, MINIMAL_CARDINAL, true);
        drawLabel(c, cx, cy, r, 180, "S", sizePx * 0.17f, MINIMAL_CARDINAL, true);
        drawLabel(c, cx, cy, r, 270, "W", sizePx * 0.17f, MINIMAL_CARDINAL, true);

        // 針は細長い菱形: 北半分は赤、南半分は白
        Path needle = new Path();
        needle.moveTo(cx, cy - r * 0.62f);
        needle.lineTo(cx + r * 0.055f, cy);
        needle.lineTo(cx - r * 0.055f, cy);
        needle.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(MINIMAL_NORTH_NEEDLE);
        c.drawPath(needle, p);
        Path tail = new Path();
        tail.moveTo(cx, cy + r * 0.62f);
        tail.lineTo(cx + r * 0.055f, cy);
        tail.lineTo(cx - r * 0.055f, cy);
        tail.close();
        p.setColor(MINIMAL_SOUTH_NEEDLE);
        c.drawPath(tail, p);

        c.restore();

        // 中心は小さい白点
        p.setStyle(Paint.Style.FILL);
        p.setColor(MINIMAL_CENTER);
        c.drawCircle(cx, cy, Math.max(2.5f, sizePx * 0.018f), p);

        // 上部に固定の赤マーカー
        drawMarker(c, cx, sizePx, MINIMAL_MARKER);
    }

    /** スタイル3 ローズ: 黒盤のポケットコンパス＋コンパスローズ。 */
    private static void drawRose(Canvas c, float cx, float cy, float r, int sizePx, float bearingDeg) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 盤面 (黒)
        p.setStyle(Paint.Style.FILL);
        p.setColor(ROSE_FACE);
        c.drawCircle(cx, cy, r, p);
        // 外周: 銀灰色の細いリング
        p.setStyle(Paint.Style.STROKE);
        p.setColor(ROSE_RING);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.012f));
        c.drawCircle(cx, cy, r - p.getStrokeWidth(), p);

        float rot = bearingDeg >= 0 ? -CompassState.normalize(bearingDeg) : 0f;
        c.save();
        c.rotate(rot, cx, cy);

        // 目盛り (15°ごと、45°ごと長く、白)
        p.setStyle(Paint.Style.STROKE);
        p.setColor(ROSE_TICKS);
        for (int deg = 0; deg < 360; deg += 15) {
            boolean major = deg % 45 == 0;
            float len = r * (major ? 0.08f : 0.05f);
            p.setStrokeWidth(major ? Math.max(2.5f, sizePx * 0.014f) : Math.max(1.5f, sizePx * 0.008f));
            double rad = Math.toRadians(deg - 90);
            float x1 = cx + (float) Math.cos(rad) * (r * 0.98f);
            float y1 = cy + (float) Math.sin(rad) * (r * 0.98f);
            float x2 = cx + (float) Math.cos(rad) * (r * 0.98f - len);
            float y2 = cy + (float) Math.sin(rad) * (r * 0.98f - len);
            c.drawLine(x1, y1, x2, y2, p);
        }

        // 度数の数字 (30°ごと、盤面に印刷されている扱いで一緒に回転する)
        for (int deg = 0; deg < 360; deg += 30) {
            drawDegreeNumber(c, cx, cy, r, deg, String.valueOf(deg), sizePx * 0.07f);
        }

        // コンパスローズ (針の下に8方向の星型)
        for (int i = 0; i < 8; i++) {
            int deg = i * 45;
            boolean cardinal = deg % 90 == 0;
            drawRoseSpike(c, cx, cy, r, deg, cardinal ? r * 0.58f : r * 0.44f);
        }

        // 方位文字: N/E/S/W は緑で大きく、間は NE/SE/SW/NW を白で小さく
        drawLabel(c, cx, cy, r, 0, "N", sizePx * 0.20f, ROSE_GREEN, true);
        drawLabel(c, cx, cy, r, 90, "E", sizePx * 0.17f, ROSE_GREEN, true);
        drawLabel(c, cx, cy, r, 180, "S", sizePx * 0.17f, ROSE_GREEN, true);
        drawLabel(c, cx, cy, r, 270, "W", sizePx * 0.17f, ROSE_GREEN, true);
        int[] interDeg = {45, 135, 225, 315};
        String[] interTxt = {"NE", "SE", "SW", "NW"};
        for (int i = 0; i < interDeg.length; i++) {
            drawLabel(c, cx, cy, r, interDeg[i], interTxt[i], sizePx * 0.085f,
                    ROSE_INTER, false);
        }

        // 針は細め: 北半分は赤、南半分は明るい灰色
        Path needle = new Path();
        needle.moveTo(cx, cy - r * 0.55f);
        needle.lineTo(cx + r * 0.06f, cy);
        needle.lineTo(cx - r * 0.06f, cy);
        needle.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(ROSE_NEEDLE_NORTH);
        c.drawPath(needle, p);
        Path tail = new Path();
        tail.moveTo(cx, cy + r * 0.55f);
        tail.lineTo(cx + r * 0.06f, cy);
        tail.lineTo(cx - r * 0.06f, cy);
        tail.close();
        p.setColor(ROSE_NEEDLE_SOUTH);
        c.drawPath(tail, p);

        c.restore();

        // 中心は濃い色のキャップ＋灰色の輪
        float capR = Math.max(3f, sizePx * 0.035f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(ROSE_CENTER);
        c.drawCircle(cx, cy, capR, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(ROSE_RING);
        p.setStrokeWidth(Math.max(1.5f, sizePx * 0.008f));
        c.drawCircle(cx, cy, capR, p);

        // 上部に固定の赤マーカー
        drawMarker(c, cx, sizePx, ROSE_MARKER);
    }

    /**
     * コンパスローズの spike を1本描く。
     * 中心から先端へ伸びる細長い三角形を軸で2分割し、
     * 反時計回り側を白、時計回り側を灰色で塗る (古典的なローズの陰影)。
     */
    private static void drawRoseSpike(Canvas c, float cx, float cy, float r, int deg, float len) {
        double rad = Math.toRadians(deg - 90);
        float ux = (float) Math.cos(rad);
        float uy = (float) Math.sin(rad);
        // 軸に直交する単位ベクトル
        float vx = -uy;
        float vy = ux;
        float halfW = r * 0.08f;
        float tipX = cx + ux * len;
        float tipY = cy + uy * len;

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);

        // 反時計回り側 (白)
        Path light = new Path();
        light.moveTo(cx, cy);
        light.lineTo(tipX, tipY);
        light.lineTo(cx - vx * halfW, cy - vy * halfW);
        light.close();
        p.setColor(ROSE_LIGHT);
        c.drawPath(light, p);
        // 時計回り側 (灰色)
        Path dark = new Path();
        dark.moveTo(cx, cy);
        dark.lineTo(tipX, tipY);
        dark.lineTo(cx + vx * halfW, cy + vy * halfW);
        dark.close();
        p.setColor(ROSE_DARK);
        c.drawPath(dark, p);
    }

    /**
     * 外周の度数数字を1つ描く。数字は放射状に (外向きを上にして) 配置し、
     * 盤面の回転と一緒に回る。
     */
    private static void drawDegreeNumber(Canvas c, float cx, float cy, float r, int deg,
                                         String text, float textSize) {
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(ROSE_NUMBERS);
        tp.setTextSize(textSize);
        tp.setTextAlign(Paint.Align.CENTER);
        double rad = Math.toRadians(deg - 90);
        float dist = r * 0.84f;
        float x = cx + (float) Math.cos(rad) * dist;
        float y = cy + (float) Math.sin(rad) * dist;
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.drawText(text, 0, textSize * 0.35f, tp);
        c.restore();
    }

    /** 上部中央の固定マーカー (現在方位の読み取り位置)。全パターン共通の形。 */
    private static void drawMarker(Canvas c, float cx, int sizePx, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        float mw = sizePx * 0.07f;
        Path marker = new Path();
        marker.moveTo(cx - mw, sizePx * 0.005f);
        marker.lineTo(cx + mw, sizePx * 0.005f);
        marker.lineTo(cx, sizePx * 0.075f);
        marker.close();
        c.drawPath(marker, p);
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
