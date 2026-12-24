package com.wellvil.compassdeckwidget;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 「常にドライブモード」設定によるドライブモードの自動開始 (v0.2.0)。
 * 端末の起動完了 (BootReceiver) と、ウィジェットの更新 (ランチャーが
 * 起動後にウィジェットを復元した時) の2か所から呼ばれる。
 *
 * 注意: Android 12 以降、バックグラウンドからのフォアグラウンドサービス
 * 開始は制限されており、端末によっては起動直後の開始が弾かれることがある。
 * その場合は例外を握りつぶし、ウィジェットのボタンやアプリ画面からの
 * 手動開始に委ねる (best effort)。AI BOX のような車載端末では
 * 制限が緩いことが多い。
 */
public final class DriveAutoStart {

    private DriveAutoStart() {}

    /** 設定が ON で、未実行で、位置許可があれば開始を試みる。 */
    public static void tryStart(Context ctx) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        if (!CompassState.isAutoDriveEnabled(app)) return;
        if (DriveService.running) return;
        if (!LocationHelper.hasLocationPermission(app)) return;
        try {
            Intent intent = new Intent(app, DriveService.class);
            intent.setAction(DriveService.ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) {
                app.startForegroundService(intent);
            } else {
                app.startService(intent);
            }
        } catch (Exception ignored) {
            // バックグラウンド開始制限で弾かれた場合は手動開始に委ねる
        }
    }
}
