package com.evan.batterydirect;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import android.widget.FrameLayout;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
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
    private TextView hint;
    private boolean resumed, finished;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        FieldUi ui = new FieldUi(this);
        AccentPalette accent = new AccentPalette(getSharedPreferences("setup", MODE_PRIVATE)
                .getInt("accent_rgb", AccentPalette.DEFAULT));
        LinearLayout view = ui.column();
        view.setBackgroundColor(FieldUi.INK);
        getWindow().setStatusBarColor(FieldUi.INK);
        getWindow().setNavigationBarColor(FieldUi.INK);
        if (android.os.Build.VERSION.SDK_INT >= 35)
            view.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars() |
                    android.view.WindowInsets.Type.displayCutout());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return in;
            });
        LinearLayout toolbar = ui.row();
        toolbar.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6));
        TextView title = ui.heading("Scan a code", 22);
        title.setTextColor(Color.WHITE);
        toolbar.addView(title, ui.flex());
        Button cancel = new Button(this);
        cancel.setText("Cancel");
        ui.button(cancel, 0xff283a50, Color.WHITE, 0, accent);
        cancel.setOnClickListener(v -> finish());
        toolbar.addView(cancel);
        view.addView(toolbar);

        FrameLayout finder = new FrameLayout(this);
        SurfaceView preview = new SurfaceView(this);
        preview.getHolder().addCallback(this);
        finder.addView(preview, new FrameLayout.LayoutParams(-1,-1));
        // A visual guide only. The decoder still sees every pixel of each frame.
        View guide = new View(this) {
            private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                float size = Math.min(getWidth(), getHeight()) * .76f;
                float left = (getWidth()-size)/2, top = (getHeight()-size)/2;
                float right = left+size, bottom = top+size;
                ink.setColor(0x90071321);
                canvas.drawRect(0,0,getWidth(),top,ink);
                canvas.drawRect(0,bottom,getWidth(),getHeight(),ink);
                canvas.drawRect(0,top,left,bottom,ink);
                canvas.drawRect(right,top,getWidth(),bottom,ink);
                ink.setStrokeWidth(ui.dp(4));ink.setStrokeCap(Paint.Cap.ROUND);
                ink.setColor(Color.WHITE);
                canvas.save();
                for (int n=0;n<4;n++) {
                    canvas.drawLine(left,top,left+size*.12f,top,ink);
                    canvas.drawLine(left,top,left,top+size*.12f,ink);
                    canvas.rotate(90,getWidth()/2f,getHeight()/2f);
                }
                canvas.restore();
            }
        };
        guide.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        finder.addView(guide, new FrameLayout.LayoutParams(-1,-1));
        view.addView(finder, new LinearLayout.LayoutParams(-1, 0, 1));
        hint = ui.label("Center a tablet pairing code or dashboard setup code in the frame.",16,Color.WHITE);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(ui.dp(20),ui.dp(16),ui.dp(20),ui.dp(16));
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        view.addView(hint);
        setContentView(view);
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
                            if (payload != null) hint.setText("That isn’t a tablet pairing or dashboard setup QR code.");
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
