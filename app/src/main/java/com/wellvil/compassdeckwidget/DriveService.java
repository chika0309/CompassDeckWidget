package com.wellvil.compassdeckwidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;

/**
 * ドライブモード: フォアグラウンドサービス。
 * 約2秒間隔で位置を受け、方位・速度・住所を更新して全ウィジェットを再描画する。
 * 常駐通知に方位と住所を一行表示し、停止アクションを付ける。
 */
public class DriveService extends Service {

    public static final String ACTION_START = "com.wellvil.compassdeckwidget.action.START_DRIVE";
    public static final String ACTION_STOP = "com.wellvil.compassdeckwidget.action.STOP_DRIVE";

    private static final String CHANNEL_ID = "drive_mode";
    private static final int NOTIFICATION_ID = 1;
    private static final long UPDATE_INTERVAL_MS = 2000L;

    public static volatile boolean running = false;

    private LocationManager locationManager;
    private Thread geocodeThread;

    private final LocationListener listener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            handleLocation(location);
        }

        @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
        @Override public void onProviderEnabled(String provider) {}
        @Override public void onProviderDisabled(String provider) {}
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            running = false;
            // ウィジェットのボタンの表示 (開始/停止) をすぐに戻す
            CompassUpdater.renderAll(this);
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        running = true;
        startLocationUpdates();
        // ウィジェットのボタンの表示を「停止」に切り替える
        CompassUpdater.renderAll(this);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        CompassUpdater.renderAll(this);
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(listener);
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startLocationUpdates() {
        if (locationManager == null || !LocationHelper.hasLocationPermission(this)) return;
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                if (locationManager.isProviderEnabled(provider)) {
                    locationManager.requestLocationUpdates(provider, UPDATE_INTERVAL_MS, 0f, listener);
                }
            } catch (Exception ignored) {
            }
        }
        Location last = LocationHelper.getLastKnownLocation(this);
        if (last != null) handleLocation(last);
    }

    private void handleLocation(final Location location) {
        CompassState.recordGpsLocation(this, location);
        if (CompassState.needsGeocode(this, location)) {
            // Geocoder はブロッキングなので専用スレッドで (多重起動は抑制)
            if (geocodeThread == null || !geocodeThread.isAlive()) {
                geocodeThread = new Thread(() -> {
                    String addr = LocationHelper.resolveAddress(DriveService.this, location);
                    CompassState.recordAddress(DriveService.this, addr, location);
                    CompassUpdater.renderAll(DriveService.this);
                    updateNotification();
                });
                geocodeThread.start();
            }
        }
        CompassUpdater.renderAll(this);
        updateNotification();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "ドライブモード", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("ドライブモード実行中の常駐通知");
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    private String notificationLine() {
        CompassState.Reading r = CompassState.resolve(this);
        String addr = CompassState.address(this);
        StringBuilder sb = new StringBuilder();
        if (r.source == CompassState.Source.NONE) {
            sb.append("方位未取得");
        } else {
            sb.append(CompassState.dir16(r.bearing)).append(' ')
                    .append(CompassState.formatDeg(r.bearing));
            if (r.source == CompassState.Source.GPS) sb.append(" (GPS)");
            else if (r.source == CompassState.Source.MAGNETIC) sb.append(" (磁気)");
            else sb.append(" (停止中・参考)");
        }
        if (addr != null && !addr.isEmpty()) {
            sb.append(" ・ ").append(addr);
        }
        return sb.toString();
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent openPi = PendingIntent.getActivity(this, 100, openIntent, flags);

        Intent stopIntent = new Intent(this, DriveService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 101, stopIntent, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_launcher_compass)
                .setContentTitle("CompassDeck Widget ドライブモード")
                .setContentText(notificationLine())
                .setContentIntent(openPi)
                .addAction(0, "停止", stopPi)
                .setOngoing(true)
                .build();
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, buildNotification());
        }
    }
}
