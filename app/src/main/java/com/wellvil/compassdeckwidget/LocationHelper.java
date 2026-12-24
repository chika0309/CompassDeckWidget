package com.wellvil.compassdeckwidget;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.HandlerThread;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/**
 * 位置取得と住所変換。天気ウィジェットで実証した方式を流用:
 * last known が新しければそれ、古ければ能動測位、失敗時は古い last known。
 */
public final class LocationHelper {

    private static final long LAST_KNOWN_FRESH_MS = 30 * 1000L;
    private static final Pattern POSTAL = Pattern.compile("^〒\\d{3}-\\d{4}\\s*");

    private LocationHelper() {}

    public static boolean hasLocationPermission(Context ctx) {
        return ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    public static Location getLastKnownLocation(Context ctx) {
        if (!hasLocationPermission(ctx)) return null;
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        Location best = null;
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (Exception ignored) {
            }
        }
        return best;
    }

    public static final class LocationResult {
        public final Location location;
        public final boolean stale;

        LocationResult(Location location, boolean stale) {
            this.location = location;
            this.stale = stale;
        }
    }

    /** ワーカースレッドで呼ぶこと。 */
    public static LocationResult acquireLocation(Context ctx) {
        Location last = getLastKnownLocation(ctx);
        if (last != null && System.currentTimeMillis() - last.getTime() < LAST_KNOWN_FRESH_MS) {
            return new LocationResult(last, false);
        }
        Location fresh = requestCurrentLocation(ctx);
        if (fresh != null) return new LocationResult(fresh, false);
        if (last != null) return new LocationResult(last, true);
        return new LocationResult(null, false);
    }

    private static Location requestCurrentLocation(Context ctx) {
        if (!hasLocationPermission(ctx)) return null;
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                if (!lm.isProviderEnabled(provider)) continue;
            } catch (Exception e) {
                continue;
            }
            Location l = requestSingle(ctx, lm, provider, 6);
            if (l != null) return l;
        }
        return null;
    }

    private static Location requestSingle(Context ctx, LocationManager lm, String provider, long timeoutSec) {
        final AtomicReference<Location> ref = new AtomicReference<>();
        final CountDownLatch latch = new CountDownLatch(1);
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                lm.getCurrentLocation(provider, null, Executors.newSingleThreadExecutor(),
                        loc -> {
                            if (loc != null) ref.set(loc);
                            latch.countDown();
                        });
                latch.await(timeoutSec, TimeUnit.SECONDS);
            } else {
                HandlerThread ht = new HandlerThread("compass-single-update");
                ht.start();
                LocationListener listener = new LocationListener() {
                    @Override public void onLocationChanged(Location location) {
                        ref.set(location);
                        latch.countDown();
                    }
                    @Override public void onStatusChanged(String p, int s, Bundle e) {}
                    @Override public void onProviderEnabled(String p) {}
                    @Override public void onProviderDisabled(String p) { latch.countDown(); }
                };
                try {
                    lm.requestSingleUpdate(provider, listener, ht.getLooper());
                } catch (Exception e) {
                    ht.quitSafely();
                    return null;
                }
                boolean done = latch.await(timeoutSec, TimeUnit.SECONDS);
                try { lm.removeUpdates(listener); } catch (Exception ignored) {}
                ht.quitSafely();
                return done ? ref.get() : null;
            }
        } catch (Exception ignored) {
        }
        return ref.get();
    }

    // ---------- 住所 ----------

    /**
     * Geocoder で住所文字列を作る。getAddressLine(0) から先頭の「日本、〒xxx-xxxx 」を除去する。
     * 失敗時は緯度経度表記にフォールバックする。ワーカースレッドで呼ぶこと。
     */
    public static String resolveAddress(Context ctx, Location loc) {
        try {
            Geocoder geocoder = new Geocoder(ctx, Locale.JAPAN);
            @SuppressWarnings("deprecation")
            List<Address> list = geocoder.getFromLocation(loc.getLatitude(), loc.getLongitude(), 1);
            if (list != null && !list.isEmpty()) {
                Address a = list.get(0);
                String line = a.getAddressLine(0);
                if (line != null && !line.trim().isEmpty()) {
                    return cleanAddressLine(line);
                }
                // addressLine が無い場合は要素から組み立てる
                StringBuilder sb = new StringBuilder();
                appendPart(sb, a.getAdminArea());
                appendPart(sb, a.getLocality());
                appendPart(sb, a.getSubLocality());
                appendPart(sb, a.getThoroughfare());
                appendPart(sb, a.getSubThoroughfare());
                if (sb.length() > 0) return sb.toString();
            }
        } catch (Exception ignored) {
        }
        return formatLatLon(loc);
    }

    public static String cleanAddressLine(String line) {
        String s = line.trim();
        s = s.replaceFirst("^日本[、,]?\\s*", "");
        s = POSTAL.matcher(s).replaceFirst("");
        return s.trim();
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (part != null && !part.isEmpty() && sb.indexOf(part) < 0) sb.append(part);
    }

    public static String formatLatLon(Location loc) {
        return String.format(Locale.JAPAN, "北緯%.4f 東経%.4f", loc.getLatitude(), loc.getLongitude());
    }
}
