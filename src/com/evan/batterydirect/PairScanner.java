package com.evan.batterydirect;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.os.Build;
import android.os.Bundle;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressWarnings("deprecation")
public final class PairScanner extends Activity implements SurfaceHolder.Callback {
    static final String RESULT = "pairing";
    static final String ERROR = "scanner_error";
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private SurfaceHolder surface;
    private Camera camera;
    private ScannerView scanner;
    private boolean resumed, finished;

    @Override public void onCreate(Bundle state) {
        android.content.SharedPreferences prefs=getSharedPreferences("setup",MODE_PRIVATE);
        Appearance appearance=Appearance.saved(prefs.getString(Appearance.KEY,null));
        boolean systemDark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                ==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        UiColors colors=appearance.isDark(systemDark)?UiColors.DARK:UiColors.LIGHT;
        setTheme(colors.dark?R.style.ManagerDark:R.style.ManagerLight);
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        AccentPalette accent = new AccentPalette(prefs.getInt("accent_rgb", AccentPalette.DEFAULT),colors);
        getWindow().setStatusBarColor(colors.surface);
        getWindow().setNavigationBarColor(colors.surface);
        SurfaceView preview = new SurfaceView(this);
        preview.getHolder().addCallback(this);
        scanner = new ScannerView(this, preview, accent, colors, this::finish);
        setContentView(scanner);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getInsetsController();
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (bars != null) bars.setSystemBarsAppearance(colors.dark?0:light, light);
        } else {
            View decor = getWindow().getDecorView();
            int light=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~light)|(colors.dark?0:light));
        }
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera();
        else requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request != 1) return;
        if (grants.length == 0 || grants[0] != PackageManager.PERMISSION_GRANTED)
            fail("Camera permission is off. Allow it in Settings or use manual pairing.");
        else openCamera();
    }
    @Override protected void onPause() { resumed = false; closeCamera(); super.onPause(); }
    @Override protected void onDestroy() { decoder.shutdownNow(); super.onDestroy(); }
    @Override public void surfaceCreated(SurfaceHolder holder) { surface = holder; openCamera(); }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}
    @Override public void surfaceDestroyed(SurfaceHolder holder) { surface = null; closeCamera(); }

    private void openCamera() {
        if (!resumed || finished || isFinishing() || camera != null || surface == null ||
            checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            Camera.CameraInfo info = new Camera.CameraInfo();
            int id = 0;
            while (id < Camera.getNumberOfCameras()) {
                Camera.getCameraInfo(id, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) break;
                id++;
            }
            if (id == Camera.getNumberOfCameras()) { fail("No rear camera. Use manual pairing instead."); return; }
            camera = Camera.open(id);
            camera.setErrorCallback((error, source) -> {
                if (camera == source) fail("Camera stopped. Try scanning again or use manual pairing.");
            });
            Camera.Parameters parameters = camera.getParameters();
            parameters.setPreviewFormat(ImageFormat.NV21);
            List<String> focus = parameters.getSupportedFocusModes();
            if (focus != null && focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            int rotation = getWindowManager().getDefaultDisplay().getRotation() * 90;
            camera.setDisplayOrientation((info.orientation - rotation + 360) % 360);
            camera.setParameters(parameters);
            Camera.Size size = camera.getParameters().getPreviewSize();
            camera.setPreviewDisplay(surface);
            camera.startPreview();
            scanner.cameraReady();
            nextFrame(camera, size.width, size.height);
        } catch (IOException | RuntimeException e) {
            fail("Could not open the camera. Try again or use manual pairing.");
        }
    }

    private void nextFrame(Camera source, int width, int height) {
        if (camera != source || finished || isFinishing()) return;
        try {
            source.setOneShotPreviewCallback((frame, from) -> {
                if (camera != from || finished || isFinishing()) return;
                decoder.execute(() -> {
                    String payload = PairQr.read(frame, width, height);
                    runOnUiThread(() -> {
                        if (camera != from || finished || isFinishing()) return;
                        if (Pairing.decode(payload) != null || DashboardSetup.decode(payload) != null) {
                            finished = true;
                            setResult(RESULT_OK, new Intent().putExtra(RESULT, payload));
                            finish();
                        } else {
                            scanner.noMatch(payload != null);
                            nextFrame(from, width, height);
                        }
                    });
                });
            });
        } catch (RuntimeException e) {
            fail("Could not read the camera. Try again or use manual pairing.");
        }
    }

    private void fail(String message) {
        if (finished) return;
        finished = true;
        closeCamera();
        setResult(RESULT_CANCELED, new Intent().putExtra(ERROR, message));
        finish();
    }
    private void closeCamera() {
        Camera old = camera;
        camera = null;
        if (old == null) return;
        try { old.setOneShotPreviewCallback(null); old.stopPreview(); }
        catch (RuntimeException ignored) {}
        finally { old.release(); }
    }
}
