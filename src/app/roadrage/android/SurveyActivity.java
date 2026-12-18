package app.roadrage.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.view.TextureView;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import app.roadrage.core.Box;
import app.roadrage.core.CarColour;
import app.roadrage.core.ColourClassifier;
import app.roadrage.core.Detection;
import app.roadrage.core.SurveyRecord;

/**
 * Colour survey (a separate test app, not the kids' game): shows what the game's camera and
 * colour reader see, lets the tester freeze a frame, tap a car and say its real colour, and
 * keeps the result with shrunken pictures. Nothing leaves the phone until the tester presses Send.
 */
public final class SurveyActivity extends Activity implements SurveyView.Listener {
    private static final String TAG = "RoadRageSurvey";
    private static final int CAMERA_REQUEST = 1;

    private TextureView textureView;
    private SurveyView view;
    private SurveyStore store;
    private CameraSource camera;
    private CarDetector detector;
    private final FrameConverter converter = new FrameConverter();
    private HandlerThread detectThread;
    private Handler detectHandler;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean busy, resumed, frozen;
    private volatile int session;

    /** The latest frame and what was found in it, copied so a freeze keeps exactly what was shown. */
    static final class Frame {
        int[] argb;
        int width, height;
        ColourClassifier.Light light;
        List<Detection> found;
        String id;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Ui.hideSystemBars(this);
        store = new SurveyStore(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        textureView = new TextureView(this);
        root.addView(textureView, new FrameLayout.LayoutParams(-1, -1));
        view = new SurveyView(this, this);
        view.setSaved(store.count());
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        detectThread = new HandlerThread("survey-detect");
        detectThread.start();
        detectHandler = new Handler(detectThread.getLooper());
    }

    @Override protected void onResume() {
        super.onResume();
        Ui.hideSystemBars(this);
        resumed = true;
        session++;
        if (hasCamera()) startCamera();
        else if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST);
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        session++;
        if (camera != null) { camera.close(); camera = null; }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        detectHandler.post(new Runnable() {
            @Override public void run() { if (detector != null) { detector.close(); detector = null; } }
        });
        detectThread.quitSafely();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code != CAMERA_REQUEST) return;
        if (hasCamera()) { if (resumed) startCamera(); }
        else Toast.makeText(this, "The survey needs the camera.", Toast.LENGTH_LONG).show();
    }

    private boolean hasCamera() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void startCamera() {
        if (camera != null) return;
        if (textureView.isAvailable()) { openCamera(textureView.getSurfaceTexture()); return; }
        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { if (resumed) openCamera(s); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { fitPreview(); }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
        });
    }

    private void openCamera(SurfaceTexture texture) {
        if (camera != null || !resumed || !hasCamera()) return;
        final int s = session;
        final CameraSource cam = new CameraSource();
        camera = cam;
        cam.open(texture, getWindowManager().getDefaultDisplay().getRotation(), new CameraSource.FrameListener() {
            @Override public void onFrame(final byte[] nv21, final int width, final int height, final int rotation, final Runnable done) {
                if (busy || frozen || s != session) { done.run(); return; }
                busy = true;
                detectHandler.post(new Runnable() {
                    @Override public void run() {
                        try {
                            if (s != session) { done.run(); return; }
                            try {
                                // Exactly as the game does it, so the survey sees what the game sees.
                                int step = Math.max(1, Math.max(width, height) / 640);
                                converter.convert(nv21, width, height, rotation, step);
                            } finally {
                                done.run();
                            }
                            if (detector == null) detector = new CarDetector(SurveyActivity.this);
                            List<Detection> found = detector.detect(converter.argb, converter.outWidth, converter.outHeight);
                            final Frame f = new Frame();
                            f.argb = converter.argb.clone();
                            f.width = converter.outWidth;
                            f.height = converter.outHeight;
                            f.light = ColourClassifier.light(f.argb, f.width, f.height);
                            f.found = new ArrayList<>(found);
                            main.post(new Runnable() {
                                @Override public void run() { if (!frozen && s == session) view.setLive(f); }
                            });
                        } catch (Throwable t) {
                            Log.e(TAG, "Detection failed", t);
                            if (detector != null) { try { detector.close(); } catch (Throwable ignored) { } detector = null; }
                        } finally {
                            busy = false;
                        }
                    }
                });
            }
        }, new CameraSource.OpenCallback() {
            @Override public void onOpened(final boolean ok) {
                main.post(new Runnable() {
                    @Override public void run() {
                        if (cam != camera) { if (!ok) cam.close(); return; }
                        if (!ok) {
                            cam.close();
                            camera = null;
                            Toast.makeText(SurveyActivity.this, "The camera wouldn't start.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        fitPreview();
                    }
                });
            }
        });
    }

    private void fitPreview() {
        if (camera == null || camera.previewWidth() == 0) return;
        boolean swap = camera.rotation() == 90 || camera.rotation() == 270;
        int imgW = swap ? camera.previewHeight() : camera.previewWidth();
        int imgH = swap ? camera.previewWidth() : camera.previewHeight();
        view.setImageSize(imgW, imgH);
        float vw = textureView.getWidth(), vh = textureView.getHeight();
        if (vw <= 0 || vh <= 0) return;
        float[] d = view.displayRect();
        Matrix m = new Matrix();
        m.setScale(d[2] / vw, d[3] / vh, vw / 2f, vh / 2f);
        textureView.setTransform(m);
    }

    // ----- SurveyView.Listener -----

    @Override public void onFreeze() {
        Frame f = view.live();
        if (f == null) return;
        frozen = true;
        f.id = store.nextFrameId();
        view.freeze(f);
    }

    @Override public void onUnfreeze() {
        frozen = false;
        view.unfreeze();
    }

    @Override public void onLabel(Frame f, Detection d, CarColour label) {
        SurveyRecord r = new SurveyRecord();
        r.frame = f.id;
        r.frameWidth = f.width;
        r.frameHeight = f.height;
        r.label = label;
        r.app = d.colour;
        r.also = d.also;
        r.score = d.score;
        r.light = f.light;
        r.box = d.box.copy();
        ColourClassifier.Result read = ColourClassifier.classifyBox(f.argb, f.width, f.height, d.box, f.light);
        r.share = read.share;
        r.band = ColourClassifier.bodySample(f.argb, f.width, f.height, d.box);
        r.device = Build.MANUFACTURER + " " + Build.MODEL;
        r.version = versionName();
        try {
            store.save(r, f);
            view.setSaved(store.count());
            view.markLabelled(d, label);
        } catch (Exception e) {
            Log.e(TAG, "Save failed", e);
            Toast.makeText(this, "Couldn't save that one.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onSend() {
        if (store.count() == 0) {
            Toast.makeText(this, "Nothing saved yet. Freeze a picture and label a car first.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            File zip = store.zip();
            Uri uri = SurveyFiles.uriFor(this, zip);
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("application/zip")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_SUBJECT, zip.getName())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Send the survey data"));
        } catch (Exception e) {
            Log.e(TAG, "Zip failed", e);
            Toast.makeText(this, "Couldn't pack the data.", Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onClearAsked() {
        new AlertDialog.Builder(this)
                .setTitle("Delete all " + store.count() + " saved cars?")
                .setMessage("Only do this after you've sent them.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        store.clear();
                        view.setSaved(0);
                    }
                })
                .setNegativeButton("Keep", null)
                .show();
    }

    @Override public void onBackPressed() {
        if (frozen) onUnfreeze(); else super.onBackPressed();
    }

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }
}
