package com.wellvil.compassdeckwidget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

/** 全サイズ共通の AppWidgetProvider 基底クラス。描画・取得は CompassUpdater に委譲する。 */
public abstract class BaseCompassWidgetProvider extends AppWidgetProvider {

    protected abstract CompassUpdater.Kind kind();

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        // まず現在の状態で即描画し、その後バックグラウンドで取り直す
        CompassUpdater.renderKind(context, kind());
        startRefresh(context);
        // 「常にドライブモード」の保険: ランチャーが起動後にウィジェットを
        // 復元したタイミングでも自動開始を試みる (v0.2.0)
        DriveAutoStart.tryStart(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (CompassUpdater.ACTION_REFRESH.equals(intent.getAction())) {
            startRefresh(context);
        }
    }

    private void startRefresh(Context context) {
        final Context appCtx = context.getApplicationContext();
        final PendingResult result = goAsync();
        new Thread(() -> {
            try {
                CompassUpdater.refreshAndRenderAll(appCtx);
            } finally {
                result.finish();
            }
        }).start();
    }
}
