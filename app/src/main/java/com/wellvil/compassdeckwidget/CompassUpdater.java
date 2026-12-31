package com.wellvil.compassdeckwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.location.Location;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** ウィジェットの描画と再取得処理。 */
public final class CompassUpdater {

    public static final String ACTION_REFRESH = "com.wellvil.compassdeckwidget.ACTION_REFRESH";

    public enum Kind {
        WIDE(WideWidgetProvider.class, R.layout.widget_layout_wide, 320),
        MINI(MiniWidgetProvider.class, R.layout.widget_layout_mini, 240);

        final Class<?> providerClass;
        final int layoutId;
        final int dialPx;

        Kind(Class<?> providerClass, int layoutId, int dialPx) {
            this.providerClass = providerClass;
            this.layoutId = layoutId;
            this.dialPx = dialPx;
        }
    }

    private CompassUpdater() {}

    /** 位置を取り直して状態を更新し、全ウィジェットを再描画する。ワーカースレッドで呼ぶこと。 */
    public static void refreshAndRenderAll(Context ctx) {
        // v0.3.5: アップデート確認を位置の再取得に相乗り (間隔制限つき)
        UpdateChecker.maybeCheckAsync(ctx);
        LocationHelper.LocationResult r = LocationHelper.acquireLocation(ctx);
        if (r.location != null) {
            CompassState.recordGpsLocation(ctx, r.location);
            if (CompassState.needsGeocode(ctx, r.location)) {
                String addr = LocationHelper.resolveAddress(ctx, r.location);
                CompassState.recordAddress(ctx, addr, r.location);
            }
        }
        renderAll(ctx);
    }

    /** 再取得せず、現在の状態で全ウィジェットを再描画する。 */
    public static void renderAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        for (Kind kind : Kind.values()) {
            ComponentName comp = new ComponentName(ctx, kind.providerClass);
            int[] ids = mgr.getAppWidgetIds(comp);
            for (int id : ids) {
                mgr.updateAppWidget(id, buildViews(ctx, kind, id));
            }
        }
    }

    public static void renderKind(Context ctx, Kind kind) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        ComponentName comp = new ComponentName(ctx, kind.providerClass);
        int[] ids = mgr.getAppWidgetIds(comp);
        for (int id : ids) {
            mgr.updateAppWidget(id, buildViews(ctx, kind, id));
        }
    }

    /**
     * 背景用の角丸矩形 Bitmap (v0.3.4)。
     * ベース色は従来の @drawable/bg_widget と同じ #17324A で、
     * 不透明度設定 (bg_alpha_pct) を alpha に反映する。角の丸みは短辺の約9%。
     */
    private static Bitmap buildBgBitmap(Kind kind, int alphaPct) {
        int w = kind == Kind.WIDE ? 480 : 320;
        int h = kind == Kind.WIDE ? 240 : 320;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int alpha = Math.round(alphaPct * 255f / 100f);
        paint.setColor(Color.argb(alpha, 23, 50, 74));
        float radius = Math.min(w, h) * 0.09f;
        canvas.drawRoundRect(new RectF(0, 0, w, h), radius, radius, paint);
        return bmp;
    }

    private static RemoteViews buildViews(Context ctx, Kind kind, int appWidgetId) {
        RemoteViews views = new RemoteViews(ctx.getPackageName(), kind.layoutId);
        CompassState.Reading reading = CompassState.resolve(ctx);

        views.setImageViewBitmap(R.id.iv_bg,
                buildBgBitmap(kind, CompassState.getBgAlphaPct(ctx)));

        Bitmap dial = CompassDrawer.drawDial(kind.dialPx, reading.bearing,
                CompassState.getDialStyle(ctx));
        views.setImageViewBitmap(R.id.img_dial, dial);

        String dirText = reading.source == CompassState.Source.NONE
                ? "--" : CompassState.dir16(reading.bearing);
        String degText = reading.source == CompassState.Source.NONE
                ? "---°" : CompassState.formatDeg(reading.bearing);
        views.setTextViewText(R.id.tv_dir, dirText);
        views.setTextViewText(R.id.tv_deg, degText);
        // 3文字の方位 (西南西など) では方位文字を縮め、角度の折り返しを防ぐ (v0.2.1)
        float dirBaseSp = kind == Kind.WIDE ? 32f : 20f;
        views.setTextViewTextSize(R.id.tv_dir, TypedValue.COMPLEX_UNIT_SP,
                CompassState.dirTextSizeSp(dirBaseSp, dirText));

        if (kind == Kind.WIDE) {
            String speedLine = CompassState.formatSpeed(reading.speedKmh);
            if (reading.source == CompassState.Source.GPS) {
                speedLine += " ・ GPS";
            } else if (reading.source == CompassState.Source.MAGNETIC) {
                speedLine += " ・ 磁気";
            }
            views.setTextViewText(R.id.tv_speed, speedLine);
            // 「速度を表示する」設定 (v0.3.3)。OFF の時は速度行を隠す
            views.setViewVisibility(R.id.tv_speed,
                    CompassState.isShowSpeedEnabled(ctx) ? View.VISIBLE : View.GONE);

            String addr = CompassState.address(ctx);
            views.setTextViewText(R.id.tv_address, addr != null ? addr : "住所未取得");

            long locTime = CompassState.locationTime(ctx);
            String updated = locTime > 0
                    ? new SimpleDateFormat("HH:mm", Locale.JAPAN).format(new Date(locTime)) + " 取得"
                    : "--:-- 取得";
            views.setTextViewText(R.id.tv_updated, updated);

            String status = "";
            if (reading.source == CompassState.Source.HOLD) {
                status = "停止中（方位は参考）";
            } else if (reading.source == CompassState.Source.NONE) {
                status = CompassState.hasLocation(ctx) ? "方位未取得" : "位置未取得";
            }
            views.setTextViewText(R.id.tv_status, status);
        }

        // 本体タップ = アプリを開く
        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent openPi = PendingIntent.getActivity(ctx, appWidgetId * 10 + 1, openIntent, flags);
        views.setOnClickPendingIntent(R.id.widget_root, openPi);

        // ↻ ボタン = その場で再取得 (アプリは開かない)
        Intent refreshIntent = new Intent(ctx, kind.providerClass);
        refreshIntent.setAction(ACTION_REFRESH);
        refreshIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[]{appWidgetId});
        PendingIntent refreshPi = PendingIntent.getBroadcast(ctx, appWidgetId * 10 + 2, refreshIntent, flags);
        views.setOnClickPendingIntent(R.id.btn_refresh, refreshPi);

        if (kind == Kind.WIDE) {
            // ⚙ ボタン (v0.3.5): 行き先は本体タップと同じアプリ画面。
            // 新しい版がある間は金色にして知らせる (通知の代わり)。
            PendingIntent settingsPi = PendingIntent.getActivity(
                    ctx, appWidgetId * 10 + 4, openIntent, flags);
            views.setOnClickPendingIntent(R.id.btn_settings, settingsPi);
            views.setTextColor(R.id.btn_settings,
                    UpdateChecker.hasUpdate(ctx) ? 0xFFFFC107 : 0xFFFFFFFF);
        }

        if (kind == Kind.WIDE) {
            // ドライブモード開始/停止ボタン (v0.2.0)。
            // ウィジェットからのタップはユーザー操作として扱われ、
            // フォアグラウンドサービスの開始制限の例外になる。
            boolean running = DriveService.running;
            views.setTextViewText(R.id.btn_drive, running ? "⏸ ドライブ停止" : "▶ ドライブ開始");
            Intent driveIntent = new Intent(ctx, DriveService.class);
            driveIntent.setAction(running ? DriveService.ACTION_STOP : DriveService.ACTION_START);
            PendingIntent drivePi;
            if (!running && Build.VERSION.SDK_INT >= 26) {
                drivePi = PendingIntent.getForegroundService(
                        ctx, appWidgetId * 10 + 3, driveIntent, flags);
            } else {
                drivePi = PendingIntent.getService(
                        ctx, appWidgetId * 10 + 3, driveIntent, flags);
            }
            views.setOnClickPendingIntent(R.id.btn_drive, drivePi);
        }

        return views;
    }
}
