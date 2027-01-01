package com.wellvil.compassdeckwidget;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * アプリ画面 = 本格コンパス画面。
 * センサーで滑らかに回るコンパス盤、方位文字・角度、GPS 状態、現在地の住所を表示する。
 * センサー方位は随時 SharedPreferences に保存し、ウィジェットの磁気フォールバックに使う。
 */
public class MainActivity extends Activity implements SensorEventListener, LocationListener {

    private static final int REQ_LOCATION = 42;
    private static final int REQ_NOTIFICATION = 43;
    private static final int REQ_BG_LOCATION = 44;

    private CompassView compassView;
    private TextView tvDir, tvDeg, tvSource, tvAddress, tvGps, tvSensor;
    private Button btnPermission, btnDrive, btnBgLoc;
    private CheckBox chkAutoDrive;
    private CheckBox chkShowSpeed;
    private Spinner spDialStyle;
    private TextView tvBgValue;
    private SeekBar sbBg;
    /** 設定 UI の初期バインド中はスピナーの選択イベントを無視する。 */
    private boolean bindingUi = false;

    private SensorManager sensorManager;
    private Sensor rotationSensor;
    private Sensor accelSensor;
    private Sensor magSensor;
    private boolean usingRotationVector = false;

    private final float[] rotationMatrix = new float[9];
    private final float[] orientation = new float[3];
    private final float[] accelValues = new float[3];
    private final float[] magValues = new float[3];
    private boolean hasAccel = false;
    private boolean hasMag = false;

    // ローパスフィルタ (単位円上の平滑化で 0/360 の境界を正しく扱う)
    private double smoothSin = 0;
    private double smoothCos = 1;
    private boolean hasSmooth = false;
    private float currentAzimuth = 0f;
    private long lastMagSaveMs = 0;

    private LocationManager locationManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        compassView = findViewById(R.id.compass_view);
        tvDir = findViewById(R.id.tv_dir);
        tvDeg = findViewById(R.id.tv_deg);
        tvSource = findViewById(R.id.tv_source);
        tvAddress = findViewById(R.id.tv_address);
        tvGps = findViewById(R.id.tv_gps);
        tvSensor = findViewById(R.id.tv_sensor);
        btnPermission = findViewById(R.id.btn_permission);
        btnDrive = findViewById(R.id.btn_drive);
        btnBgLoc = findViewById(R.id.btn_bg_loc);
        chkAutoDrive = findViewById(R.id.chk_auto_drive);
        chkShowSpeed = findViewById(R.id.chk_show_speed);
        spDialStyle = findViewById(R.id.sp_dial_style);
        tvBgValue = findViewById(R.id.tv_bg_value);
        sbBg = findViewById(R.id.sb_bg);

        // バージョン表示は実行時に取得する (v0.2.0、音楽プレーヤーと同じ方式)
        TextView tvVersion = findViewById(R.id.tv_version);
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            tvVersion.setText("CompassDeck Widget v" + v + " / by wellvil");
        } catch (Exception ignored) {
            // 取得できない場合はレイアウトの文言のまま
        }

        setupUpdateUi();
        UpdateChecker.maybeCheckAsync(this);

        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
            usingRotationVector = rotationSensor != null;
        }
        updateSensorText();

        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);

        btnPermission.setOnClickListener(v -> requestPermissions(
                new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION));

        btnDrive.setOnClickListener(v -> {
            if (DriveService.running) {
                stopService(new Intent(this, DriveService.class));
                btnDrive.postDelayed(this::updateDriveButton, 300);
            } else {
                if (!LocationHelper.hasLocationPermission(this)) {
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
                    return;
                }
                if (Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATION);
                }
                Intent intent = new Intent(this, DriveService.class);
                intent.setAction(DriveService.ACTION_START);
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(intent);
                } else {
                    startService(intent);
                }
                btnDrive.postDelayed(this::updateDriveButton, 300);
            }
        });

        // 盤面デザイン設定 (v0.3.4 でプルダウン化。項目順 = dial_style の値 0〜3)。
        // 選んだら即保存し、画面とウィジェットへ反映する
        String[] dialNames = {"ネイビー", "クラシック", "ミニマル", "ローズ"};
        ArrayAdapter<String> dialAdapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, dialNames) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                // 閉じた状態は濃色の画面背景に合わせ白文字にする
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(0xFFFFFFFF);
                tv.setTextSize(14f);
                return tv;
            }
        };
        dialAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spDialStyle.setAdapter(dialAdapter);
        bindingUi = true;
        spDialStyle.setSelection(CompassState.getDialStyle(this));
        bindingUi = false;
        spDialStyle.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (bindingUi) return;
                CompassState.setDialStyle(MainActivity.this, position);
                compassView.invalidate();
                CompassUpdater.renderAll(MainActivity.this);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // 背景の不透明度設定 (v0.3.4、WeatherDeck と同じ方式)。
        // ドラッグ中はラベルだけ更新し、離した時に保存＋ウィジェットへ反映する
        sbBg.setProgress(CompassState.getBgAlphaPct(this));
        updateBgLabel();
        sbBg.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                updateBgLabel();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                CompassState.setBgAlphaPct(MainActivity.this, seekBar.getProgress());
                CompassUpdater.renderAll(MainActivity.this);
            }
        });

        // 「速度を表示する」設定 (v0.3.3)。変更したら即保存し、ウィジェットへ反映する
        chkShowSpeed.setChecked(CompassState.isShowSpeedEnabled(this));
        chkShowSpeed.setOnCheckedChangeListener((buttonView, isChecked) -> {
            CompassState.setShowSpeedEnabled(this, isChecked);
            CompassUpdater.renderAll(this);
        });

        // 「常にドライブモード」設定 (v0.2.0)。ON にしたら、その場でも開始する
        chkAutoDrive.setChecked(CompassState.isAutoDriveEnabled(this));
        chkAutoDrive.setOnCheckedChangeListener((buttonView, isChecked) -> {
            CompassState.setAutoDriveEnabled(this, isChecked);
            if (isChecked && !DriveService.running) {
                // 開始処理 (許可チェック込み) はドライブボタンの処理をそのまま使う
                btnDrive.performClick();
            }
        });

        btnBgLoc.setOnClickListener(v -> {
            // バックグラウンド位置 (常に許可)。Android 11 以降は
            // このリクエストから設定画面に誘導される。
            if (Build.VERSION.SDK_INT >= 29) {
                requestPermissions(
                        new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                        REQ_BG_LOCATION);
            }
        });

        updatePermissionButton();
        updateDriveButton();
        updateBgLocButton();
        renderFromState();
    }

    // ---------- アップデート確認 (v0.3.5、WeatherDeck v0.5.1 の試作を展開。v0.3.6 で失敗表示と照会方式を修正) ----------

    private TextView tvUpdateStatus;
    private TextView tvUpdateUrl;
    private Button btnCheckUpdate;

    private void setupUpdateUi() {
        tvUpdateStatus = findViewById(R.id.tv_update_status);
        tvUpdateUrl = findViewById(R.id.tv_update_url);
        btnCheckUpdate = findViewById(R.id.btn_check_update);
        Button btnOpenRelease = findViewById(R.id.btn_open_release);
        if (btnCheckUpdate != null) {
            btnCheckUpdate.setOnClickListener(v -> {
                btnCheckUpdate.setEnabled(false);
                btnCheckUpdate.setText("確認中…");
                UpdateChecker.checkNowAsync(this, () -> runOnUiThread(() -> {
                    btnCheckUpdate.setEnabled(true);
                    btnCheckUpdate.setText("アップデートを確認");
                    refreshUpdateUi();
                    // v0.3.6: 照会に失敗した時は「最新の状態です」と誤表示しない
                    String msg;
                    if (UpdateChecker.lastResult(this) == UpdateChecker.RESULT_FAIL) {
                        msg = "確認できませんでした（通信エラー）。時間をおいて再度お試しください";
                    } else if (UpdateChecker.hasUpdate(this)) {
                        msg = "新しいバージョン v" + UpdateChecker.latestVersion(this) + " があります";
                    } else {
                        msg = "確認しました（最新の状態です）";
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                }));
            });
        }
        if (btnOpenRelease != null) {
            btnOpenRelease.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse(UpdateChecker.latestUrl(this))));
                } catch (Exception e) {
                    Toast.makeText(this, "開けるブラウザがありません。下に表示のアドレスを使ってください",
                            Toast.LENGTH_LONG).show();
                }
            });
        }
        refreshUpdateUi();
    }

    private void refreshUpdateUi() {
        if (tvUpdateStatus == null) return;
        String cur = UpdateChecker.currentVersion(this);
        if (UpdateChecker.lastResult(this) == UpdateChecker.RESULT_FAIL) {
            // v0.3.6: 直近の照会が失敗なら、失敗と理由が分かる表示にする
            long at = UpdateChecker.lastFailAt(this) > 0
                    ? UpdateChecker.lastFailAt(this) : UpdateChecker.lastCheckAt(this);
            String when = new java.text.SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                    .format(new java.util.Date(at));
            int code = UpdateChecker.lastHttpCode(this);
            tvUpdateStatus.setText("アップデート: 確認できませんでした（" + when + "、"
                    + (code > 0 ? "HTTP " + code : "通信エラー")
                    + "）。時間をおいて「アップデートを確認」を押してください。");
            tvUpdateStatus.setTextColor(0xFFFFFFFF);
        } else if (UpdateChecker.hasUpdate(this)) {
            tvUpdateStatus.setText("新しいバージョン v" + UpdateChecker.latestVersion(this)
                    + " があります（現在の版は v" + cur + "）");
            tvUpdateStatus.setTextColor(0xFFFFC107);
        } else if (UpdateChecker.lastCheckAt(this) > 0) {
            String when = new java.text.SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                    .format(new java.util.Date(UpdateChecker.lastCheckAt(this)));
            tvUpdateStatus.setText("アップデート: 最新版です（v" + cur + "、" + when + " 確認）");
            tvUpdateStatus.setTextColor(0xFFFFFFFF);
        } else {
            tvUpdateStatus.setText("アップデート: まだ確認していません");
            tvUpdateStatus.setTextColor(0xFFFFFFFF);
        }
        if (tvUpdateUrl != null) tvUpdateUrl.setText(UpdateChecker.latestUrl(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUpdateUi();
        if (sensorManager != null) {
            if (usingRotationVector && rotationSensor != null) {
                sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
            } else {
                if (accelSensor != null) {
                    sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_UI);
                }
                if (magSensor != null) {
                    sensorManager.registerListener(this, magSensor, SensorManager.SENSOR_DELAY_UI);
                }
            }
        }
        startGpsListening();
        updatePermissionButton();
        updateDriveButton();
        updateBgLocButton();
        renderFromState();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensorManager != null) sensorManager.unregisterListener(this);
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(this);
            } catch (Exception ignored) {
            }
        }
    }

    // ---------- センサー ----------

    @Override
    public void onSensorChanged(SensorEvent event) {
        Float azimuth = null;
        if (usingRotationVector && event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
            SensorManager.getOrientation(rotationMatrix, orientation);
            azimuth = (float) Math.toDegrees(orientation[0]);
        } else {
            if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
                System.arraycopy(event.values, 0, accelValues, 0, 3);
                hasAccel = true;
            } else if (event.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
                System.arraycopy(event.values, 0, magValues, 0, 3);
                hasMag = true;
            }
            if (hasAccel && hasMag) {
                if (SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) {
                    SensorManager.getOrientation(rotationMatrix, orientation);
                    azimuth = (float) Math.toDegrees(orientation[0]);
                }
            }
        }
        if (azimuth == null) return;

        float normalized = CompassState.normalize(azimuth);
        double rad = Math.toRadians(normalized);
        if (!hasSmooth) {
            smoothSin = Math.sin(rad);
            smoothCos = Math.cos(rad);
            hasSmooth = true;
        } else {
            double alpha = 0.12;
            smoothSin = smoothSin * (1 - alpha) + Math.sin(rad) * alpha;
            smoothCos = smoothCos * (1 - alpha) + Math.cos(rad) * alpha;
        }
        currentAzimuth = CompassState.normalize((float) Math.toDegrees(Math.atan2(smoothSin, smoothCos)));
        compassView.setAzimuth(currentAzimuth);

        // ウィジェットの磁気フォールバック用に随時保存 (最大で約0.5秒に1回)
        long now = System.currentTimeMillis();
        if (now - lastMagSaveMs >= 500) {
            lastMagSaveMs = now;
            CompassState.recordMagnetic(this, currentAzimuth);
        }
        updateDirectionTexts(CompassState.Source.MAGNETIC, currentAzimuth);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    // ---------- GPS ----------

    private void startGpsListening() {
        if (locationManager == null || !LocationHelper.hasLocationPermission(this)) return;
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                if (locationManager.isProviderEnabled(provider)) {
                    locationManager.requestLocationUpdates(provider, 1000L, 0f, this);
                }
            } catch (Exception ignored) {
            }
        }
        Location last = LocationHelper.getLastKnownLocation(this);
        if (last != null) onLocationChanged(last);
    }

    @Override
    public void onLocationChanged(Location location) {
        CompassState.recordGpsLocation(this, location);
        float speedKmh = location.hasSpeed() ? location.getSpeed() * 3.6f : -1f;
        String gpsText = String.format(Locale.JAPAN,
                "GPS: 北緯%.5f 東経%.5f ・ 速度 %s ・ GPS方位 %s",
                location.getLatitude(), location.getLongitude(),
                CompassState.formatSpeed(speedKmh),
                location.hasBearing()
                        ? CompassState.dir16(location.getBearing()) + " " + CompassState.formatDeg(location.getBearing())
                        : "---");
        tvGps.setText(gpsText);

        if (CompassState.needsGeocode(this, location)) {
            final Location loc = location;
            new Thread(() -> {
                String addr = LocationHelper.resolveAddress(this, loc);
                CompassState.recordAddress(this, addr, loc);
                runOnUiThread(() -> tvAddress.setText(addr));
            }).start();
        } else {
            String addr = CompassState.address(this);
            if (addr != null) tvAddress.setText(addr);
        }

        // 移動中は GPS 方位を優先表示する (センサーより進行方向として正しい)
        CompassState.Reading r = CompassState.resolve(this);
        if (r.source == CompassState.Source.GPS) {
            compassView.setAzimuth(r.bearing);
            updateDirectionTexts(r.source, r.bearing);
        }
        CompassUpdater.renderAll(this);
    }

    @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onProviderDisabled(String provider) {}

    // ---------- 表示 ----------

    private void updateBgLabel() {
        tvBgValue.setText(String.format(Locale.JAPAN, "背景の不透明度: %d%%", sbBg.getProgress()));
    }

    private void setDirTexts(String dir, String deg) {
        tvDir.setText(dir);
        // 3文字の方位では文字を縮める (ウィジェットと同じ規則、v0.2.1)
        tvDir.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                CompassState.dirTextSizeSp(40f, dir));
        tvDeg.setText(deg);
    }

    private void updateDirectionTexts(CompassState.Source source, float bearing) {
        setDirTexts(CompassState.dir16(bearing), CompassState.formatDeg(bearing));
        tvSource.setText("方位の出どころ: " + (source == CompassState.Source.GPS ? "GPS（進行方向）" : "磁気センサー"));
    }

    private void renderFromState() {
        CompassState.Reading r = CompassState.resolve(this);
        if (r.source == CompassState.Source.NONE) {
            setDirTexts("--", "---°");
            tvSource.setText("方位の出どころ: " + r.statusText);
        } else {
            compassView.setAzimuth(r.bearing);
            setDirTexts(CompassState.dir16(r.bearing), CompassState.formatDeg(r.bearing));
            tvSource.setText("方位の出どころ: " + r.statusText);
        }
        String addr = CompassState.address(this);
        if (addr != null) tvAddress.setText(addr);
        if (CompassState.hasLocation(this)) {
            tvGps.setText(String.format(Locale.JAPAN, "GPS: 北緯%.5f 東経%.5f",
                    CompassState.latitude(this), CompassState.longitude(this)));
        }
    }

    private void updateSensorText() {
        if (usingRotationVector) {
            tvSensor.setText("センサー: 回転ベクトルあり（磁気コンパス利用可）");
        } else if (accelSensor != null && magSensor != null) {
            tvSensor.setText("センサー: 加速度＋地磁気あり（磁気コンパス利用可）");
        } else {
            tvSensor.setText("センサー: 磁気センサーなし（移動中の GPS 方位が中心になります）");
        }
    }

    private void updatePermissionButton() {
        boolean granted = LocationHelper.hasLocationPermission(this);
        btnPermission.setVisibility(granted ? View.GONE : View.VISIBLE);
    }

    private void updateDriveButton() {
        btnDrive.setText(DriveService.running
                ? "ドライブモード停止"
                : "ドライブモード開始（ウィジェットを随時更新）");
    }

    /**
     * バックグラウンド位置の許可ボタンの表示制御 (v0.2.0)。
     * ウィジェットのボタンからドライブモードを開始するには、
     * 位置の「常に許可」が必要になる端末があるため、未許可の間だけ出す。
     * 通常の位置許可がまだの間はそちらが先なので出さない。
     */
    private void updateBgLocButton() {
        boolean show = false;
        if (Build.VERSION.SDK_INT >= 29
                && LocationHelper.hasLocationPermission(this)
                && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        != PackageManager.PERMISSION_GRANTED) {
            show = true;
        }
        btnBgLoc.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION) {
            updatePermissionButton();
            updateBgLocButton();
            startGpsListening();
        } else if (requestCode == REQ_BG_LOCATION) {
            updateBgLocButton();
        }
    }
}
