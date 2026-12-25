package com.wellvil.compassdeckwidget;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.Locale;

/**
 * 方位・速度・住所の共有状態 (SharedPreferences)。
 * ウィジェット / アプリ画面 / ドライブモードの全員がここを読み書きする。
 *
 * 方位の決定ロジック (嘘の方位を断定しない):
 *  1. GPS: 直近 (5分以内) の GPS 方位があり、速度が概ね 4 km/h 以上 → GPS 進行方向
 *  2. 磁気: アプリ画面がセンサーで記録した方位が 5分以内 → 磁気
 *  3. 保持: 過去に採用した方位を保持し「停止中（方位は参考）」と明示する
 *  4. それも無ければ「方位未取得」
 */
public final class CompassState {

    public static final String PREFS = "compass_state";

    /** GPS 方位を採用する最低速度 (km/h)。これ未満では bearing が暴れるため採用しない。 */
    public static final float GPS_MIN_SPEED_KMH = 4.0f;
    /** GPS / 磁気の記録を「新しい」とみなす上限 (ms)。 */
    public static final long FRESH_MS = 5 * 60 * 1000L;
    /** 住所を再変換する移動距離 (m)。 */
    public static final float GEOCODE_MIN_MOVE_M = 50f;
    /** 住所を再変換する最小間隔 (ms)。 */
    public static final long GEOCODE_MIN_INTERVAL_MS = 60 * 1000L;

    public enum Source { GPS, MAGNETIC, HOLD, NONE }

    public static final class Reading {
        public final Source source;
        /** 採用した方位 (0-360)。NONE の時は -1。 */
        public final float bearing;
        public final float speedKmh;
        public final String statusText;

        Reading(Source source, float bearing, float speedKmh, String statusText) {
            this.source = source;
            this.bearing = bearing;
            this.speedKmh = speedKmh;
            this.statusText = statusText;
        }
    }

    /**
     * 方位文字の表示サイズ (sp、v0.2.1)。
     * 「西南西」のような3文字の方位は、そのままだと横幅が足りず
     * 隣の角度表示が縦に折り返して崩れるため、少し縮める。
     */
    public static float dirTextSizeSp(float baseSp, String dir) {
        if (dir != null && dir.length() >= 3) return baseSp * 0.72f;
        return baseSp;
    }

    private CompassState() {}

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- 設定 ----------

    private static final String KEY_AUTO_DRIVE = "auto_drive";

    /** 「常にドライブモード」設定 (v0.2.0、既定 OFF)。端末の起動時に自動で開始する。 */
    public static boolean isAutoDriveEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTO_DRIVE, false);
    }

    public static void setAutoDriveEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_DRIVE, enabled).apply();
    }

    private static final String KEY_DIAL_STYLE = "dial_style";

    /** 盤面デザイン。0=ネイビー / 1=クラシック / 2=ミニマル (v0.3.2) / 3=ローズ (v0.3.3)。既定はネイビー。 */
    public static int getDialStyle(Context ctx) {
        int style = prefs(ctx).getInt(KEY_DIAL_STYLE, 0);
        return (style >= 0 && style <= 3) ? style : 0;
    }

    public static void setDialStyle(Context ctx, int style) {
        prefs(ctx).edit().putInt(KEY_DIAL_STYLE, style).apply();
    }

    private static final String KEY_SHOW_SPEED = "show_speed";

    /** 「速度を表示する」設定 (v0.3.3、既定 ON)。OFF の時はワイドウィジェットの速度行を隠す。 */
    public static boolean isShowSpeedEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_SPEED, true);
    }

    public static void setShowSpeedEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_SPEED, enabled).apply();
    }

    private static final String KEY_BG_ALPHA = "bg_alpha_pct";

    /** 背景の不透明度 (%) 設定 (v0.3.4、既定 100 = 不透明)。WeatherDeck と同じ方式。 */
    public static int getBgAlphaPct(Context ctx) {
        int pct = prefs(ctx).getInt(KEY_BG_ALPHA, 100);
        return Math.max(0, Math.min(100, pct));
    }

    public static void setBgAlphaPct(Context ctx, int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        prefs(ctx).edit().putInt(KEY_BG_ALPHA, clamped).apply();
    }

    // ---------- 記録 ----------

    /** GPS の位置を受けて状態を更新する。方位は速度条件を満たす時だけ記録する。 */
    public static void recordGpsLocation(Context ctx, Location loc) {
        if (loc == null) return;
        SharedPreferences.Editor e = prefs(ctx).edit();
        float speedKmh = loc.hasSpeed() ? loc.getSpeed() * 3.6f : -1f;
        e.putLong("lat_bits", Double.doubleToLongBits(loc.getLatitude()));
        e.putLong("lon_bits", Double.doubleToLongBits(loc.getLongitude()));
        e.putFloat("speed_kmh", speedKmh);
        e.putLong("loc_time", loc.getTime() > 0 ? loc.getTime() : System.currentTimeMillis());
        if (loc.hasBearing() && speedKmh >= GPS_MIN_SPEED_KMH) {
            e.putFloat("gps_bearing", normalize(loc.getBearing()));
            e.putFloat("gps_speed_kmh", speedKmh);
            e.putLong("gps_time", System.currentTimeMillis());
        }
        e.apply();
    }

    /** アプリ画面のセンサー方位を記録する (ウィジェットの磁気フォールバック用)。 */
    public static void recordMagnetic(Context ctx, float azimuthDeg) {
        SharedPreferences.Editor e = prefs(ctx).edit();
        e.putFloat("mag_bearing", normalize(azimuthDeg));
        e.putLong("mag_time", System.currentTimeMillis());
        e.apply();
    }

    public static void recordAddress(Context ctx, String address, Location loc) {
        SharedPreferences.Editor e = prefs(ctx).edit();
        e.putString("address", address);
        e.putLong("address_time", System.currentTimeMillis());
        if (loc != null) {
            e.putLong("addr_lat_bits", Double.doubleToLongBits(loc.getLatitude()));
            e.putLong("addr_lon_bits", Double.doubleToLongBits(loc.getLongitude()));
        }
        e.apply();
    }

    // ---------- 読み出し ----------

    public static Reading resolve(Context ctx) {
        SharedPreferences p = prefs(ctx);
        long now = System.currentTimeMillis();
        float speedKmh = p.getFloat("speed_kmh", -1f);

        long gpsTime = p.getLong("gps_time", 0);
        float gpsSpeed = p.getFloat("gps_speed_kmh", -1f);
        if (gpsTime > 0 && now - gpsTime <= FRESH_MS && gpsSpeed >= GPS_MIN_SPEED_KMH
                && p.contains("gps_bearing")) {
            float b = normalize(p.getFloat("gps_bearing", 0f));
            rememberAdopted(ctx, b);
            return new Reading(Source.GPS, b, speedKmh, "GPS");
        }

        long magTime = p.getLong("mag_time", 0);
        if (magTime > 0 && now - magTime <= FRESH_MS && p.contains("mag_bearing")) {
            float b = normalize(p.getFloat("mag_bearing", 0f));
            rememberAdopted(ctx, b);
            return new Reading(Source.MAGNETIC, b, speedKmh, "磁気");
        }

        if (p.contains("last_bearing")) {
            float b = normalize(p.getFloat("last_bearing", 0f));
            return new Reading(Source.HOLD, b, speedKmh, "停止中（方位は参考）");
        }

        return new Reading(Source.NONE, -1f, speedKmh, "方位未取得");
    }

    private static void rememberAdopted(Context ctx, float bearing) {
        SharedPreferences p = prefs(ctx);
        float prev = p.getFloat("last_bearing", -999f);
        if (Math.abs(prev - bearing) > 0.5f) {
            p.edit().putFloat("last_bearing", bearing)
                    .putLong("last_bearing_time", System.currentTimeMillis()).apply();
        }
    }

    public static boolean hasLocation(Context ctx) {
        return prefs(ctx).contains("lat_bits");
    }

    public static double latitude(Context ctx) {
        return Double.longBitsToDouble(prefs(ctx).getLong("lat_bits", 0));
    }

    public static double longitude(Context ctx) {
        return Double.longBitsToDouble(prefs(ctx).getLong("lon_bits", 0));
    }

    public static long locationTime(Context ctx) {
        return prefs(ctx).getLong("loc_time", 0);
    }

    public static String address(Context ctx) {
        return prefs(ctx).getString("address", null);
    }

    /** 住所の再変換が必要か (50m以上移動 or 前回変換から1分以上)。 */
    public static boolean needsGeocode(Context ctx, Location loc) {
        SharedPreferences p = prefs(ctx);
        long addrTime = p.getLong("address_time", 0);
        if (addrTime == 0 || !p.contains("addr_lat_bits")) return true;
        if (System.currentTimeMillis() - addrTime < GEOCODE_MIN_INTERVAL_MS) {
            // 1分未満でも大きく移動していたら変換する
            float[] dist = new float[1];
            Location.distanceBetween(
                    Double.longBitsToDouble(p.getLong("addr_lat_bits", 0)),
                    Double.longBitsToDouble(p.getLong("addr_lon_bits", 0)),
                    loc.getLatitude(), loc.getLongitude(), dist);
            return dist[0] >= GEOCODE_MIN_MOVE_M;
        }
        return true;
    }

    // ---------- 表記 ----------

    public static final String[] DIR16 = {
            "北", "北北東", "北東", "東北東",
            "東", "東南東", "南東", "南南東",
            "南", "南南西", "南西", "西南西",
            "西", "西北西", "北西", "北北西"
    };

    public static float normalize(float deg) {
        float d = deg % 360f;
        return d < 0 ? d + 360f : d;
    }

    public static String dir16(float deg) {
        int idx = Math.round(normalize(deg) / 22.5f) % 16;
        return DIR16[idx];
    }

    public static String formatDeg(float deg) {
        return String.format(Locale.JAPAN, "%d°", Math.round(normalize(deg)));
    }

    public static String formatSpeed(float speedKmh) {
        if (speedKmh < 0) return "-- km/h";
        return String.format(Locale.JAPAN, "%.0f km/h", speedKmh);
    }
}
