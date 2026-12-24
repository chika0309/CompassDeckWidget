package com.wellvil.compassdeckwidget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 端末の起動完了を受けて、「常にドライブモード」設定が ON の時に
 * ドライブモードの自動開始を試みる (v0.2.0)。
 * 実際の開始可否は DriveAutoStart が判定する。
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            return;
        }
        DriveAutoStart.tryStart(context);
    }
}
