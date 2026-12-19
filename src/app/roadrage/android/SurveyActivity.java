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
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.roadrage.core.Box;
import app.roadrage.core.CarColour;
import app.roadrage.core.ColourClassifier;
import app.roadrage.core.Detection;
import app.roadrage.core.SurveyLabel;
import app.roadrage.core.SurveyRecord;

/**
 * Colour survey (a separate test app, not the kids' game): shows what the game's camera and
 * colour reader see, lets the tester freeze a frame, tap a car and say its real colour, and
 * keeps the numbers. No pictures are saved: the frozen frame lives in memory only and the window
 * is kept out of screenshots (RR-023). Nothing leaves the phone until the tester presses Send.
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
    /** The generation whose car finder failed; frames stop only while that generation is current (RR-027). */
    private volatile int stalledGeneration = -1;
    private volatile int session;
    /**
     * Which stretch of unbroken camera this is. It moves on at every pause, resume and unfreeze,
     * so the trail, the failure count and the retry question never carry from one stretch to the next (RR-026).
     */
    private volatile int generation;
    private int historyGeneration = -1; // detect thread only
    private AlertDialog retryDialog;
    /** Saving and zipping run here, off the main thread (RR-025). */
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final SecureRandom random = new SecureRandom();
    /** A random name for this run of the survey: no clock time goes into the records. */
    private final String runId = hex(4);
    private int seq, failures;
    private static final int MAX_FAILURES = 3;
    /** The cars found in the last few frames, for the trail of earlier reads (RR-016). Detect thread only. */
    private final ArrayDeque<Frame> recent = new ArrayDeque<>();

    /** The latest frame and what was found in it, copied so a freeze keeps exactly what was shown. */
    static final class Frame {
        int[] argb;
        int width, height;
        ColourClassifier.Light light;
        List<Detection> found;
        String id;
        int seq;
        int[] earlierSeqs;
        List<List<Detection>> earlier;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        Ui.hideSystemBars(this);
        store = new SurveyStore(getFilesDir(), getCacheDir());
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        textureView = new TextureView(this);
        root.addView(textureView, new FrameLayout.LayoutParams(-1, -1));
        view = new SurveyView(this, this);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        detectThread = new HandlerThread("survey-detect");
        detectThread.start();
        detectHandler = new Handler(detectThread.getLooper());
        loadSaved();
    }

    /** Reads the saved cars. Until this works, nothing can be saved, sent or deleted (RR-025). */
    private void loadSaved() {
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    final SurveyStore.LoadResult r = store.load(runId);
                    final int n = store.count();
                    final int[] tally = store.tally();
                    main.post(new Runnable() {
                        @Override public void run() { view.setSaved(n, tally); if (weather.isEmpty()) onWeather(); }
                    });
                    if (r.notDeleted > 0) toast("Couldn't delete " + r.notDeleted + " old survey file(s). Try Delete all after sending.");
                    if (r.dropped > 0) toast(r.dropped + " saved line(s) couldn't be read and were left out.");
                } catch (final Exception e) {
                    Log.e(TAG, "Couldn't read saved records", e);
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (isFinishing()) return;
                            new AlertDialog.Builder(SurveyActivity.this)
                                    .setTitle("Couldn't read the saved cars")
                                    .setMessage("Nothing can be saved until they're read. Try again, or close the survey.")
                                    .setCancelable(false)
                                    .setPositiveButton("Try again", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d, int w) { loadSaved(); }
                                    })
                                    .setNegativeButton("Close", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d, int w) { finish(); }
                                    })
                                    .show();
                        }
                    });
                }
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        Ui.hideSystemBars(this);
        resumed = true;
        session++;
        generation++;
        if (hasCamera()) startCamera();
        else if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST);
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        session++;
        generation++;
        if (retryDialog != null) { retryDialog.dismiss(); retryDialog = null; }
        if (camera != null) { camera.close(); camera = null; }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        detectHandler.post(new Runnable() {
            @Override public void run() { if (detector != null) { detector.close(); detector = null; } }
        });
        detectThread.quitSafely();
        io.shutdown();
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
                if (busy || frozen || stalledGeneration == generation || s != session) { done.run(); return; }
                busy = true;
                final int g = generation;
                detectHandler.post(new Runnable() {
                    @Override public void run() {
                        try {
                            if (s != session || g != generation) { done.run(); return; }
                            if (g != historyGeneration) { recent.clear(); failures = 0; historyGeneration = g; }
                            try {
                                // Exactly as the game does it, so the survey sees what the game sees.
                                int step = Math.max(1, Math.max(width, height) / 640);
                                converter.convert(nv21, width, height, rotation, step);
                            } finally {
                                done.run();
                            }
                            if (detector == null) detector = new CarDetector(SurveyActivity.this);
                            List<Detection> found = detector.detect(converter.argb, converter.outWidth, converter.outHeight);
                            if (s != session || g != generation) return; // the camera moved on while we looked
                            final Frame f = new Frame();
                            f.argb = converter.argb.clone();
                            f.width = converter.outWidth;
                            f.height = converter.outHeight;
                            f.light = ColourClassifier.light(f.argb, f.width, f.height);
                            f.found = new ArrayList<>(found);
                            f.seq = ++seq;
                            f.earlierSeqs = new int[recent.size()];
                            f.earlier = new ArrayList<>();
                            int k = 0;
                            for (Frame e : recent) { f.earlierSeqs[k++] = e.seq; f.earlier.add(e.found); }
                            Frame kept = new Frame();
                            kept.seq = f.seq;
                            kept.found = f.found;
                            recent.addLast(kept);
                            while (recent.size() > SurveyRecord.TRAIL_FRAMES) recent.removeFirst();
                            failures = 0;
                            main.post(new Runnable() {
                                @Override public void run() { if (!frozen && s == session && g == generation) view.setLive(f); }
                            });
                        } catch (Throwable t) {
                            Log.e(TAG, "Detection failed", t);
                            if (detector != null) { try { detector.close(); } catch (Throwable ignored) { } detector = null; }
                            if (s == session && g == generation && g == historyGeneration && ++failures >= MAX_FAILURES) {
                                stalledGeneration = g;
                                main.post(new Runnable() { @Override public void run() { askRetry(g); } });
                            }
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
        f.id = hex(4);
        view.freeze(f);
    }

    @Override public void onUnfreeze() {
        generation++; // the trail doesn't reach back over the time the picture was frozen
        frozen = false;
        view.unfreeze();
    }

    /** Other: asks for a short name for the colour, such as "pearl white-blue", then saves it. */
    private static final String[] WEATHER_KEYS = {"sunny", "cloudy", "rain", "dusk", "night", "carpark"};
    private static final String[] WEATHER_NAMES = {"Sunny", "Cloudy", "Rain", "Dusk", "Night (street lights)", "Car park, indoors"};
    /** The weather for this run of the survey, set by the tester; kept with each car. Empty until set. */
    private volatile String weather = "";

    @Override public void onWeather() {
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle("What's the weather?")
                .setItems(WEATHER_NAMES, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int i) {
                        weather = WEATHER_KEYS[i];
                        view.setWeather(WEATHER_NAMES[i].split(" ")[0]);
                    }
                })
                .show();
    }

    @Override public void onOther(final Frame f, final Detection d, final String via) {
        final EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Colour words only, e.g. pearl white-blue");
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(30)});
        new AlertDialog.Builder(this)
                .setTitle("What would you call this colour?")
                .setView(name)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) {
                        onLabel(f, d, SurveyLabel.OTHER, SurveyLabel.cleanName(name.getText().toString()), via);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override public void onLabel(final Frame f, final Detection d, final SurveyLabel label, final String otherName, final String via) {
        view.setPending(f, d);
        final SurveyRecord r = new SurveyRecord();
        r.session = runId;
        r.frame = f.id;
        r.det = f.found.indexOf(d);
        r.seq = f.seq;
        r.frameWidth = f.width;
        r.frameHeight = f.height;
        r.label = label;
        r.otherName = otherName == null ? "" : otherName;
        r.via = via;
        r.weather = weather;
        r.app = d.colour;
        r.also = d.also;
        r.score = d.score;
        r.detScore = d.detScore;
        r.light = f.light;
        r.box = d.box.copy();
        ColourClassifier.Result read = ColourClassifier.classifyBox(f.argb, f.width, f.height, d.box, f.light);
        r.share = read.share;
        int[] body = ColourClassifier.bodySample(f.argb, f.width, f.height, d.box);
        r.colours = SurveyRecord.histogram(body, body.length);
        r.samples = body.length;
        r.trail = SurveyRecord.trail(f.earlierSeqs, f.earlier, f.seq, d.box);
        if (camera != null) { r.exposure = camera.exposure(); r.whiteBalance = camera.whiteBalance(); }
        r.version = versionName();
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    store.save(r);
                    final int n = store.count();
                    final int[] tally = store.tally();
                    main.post(new Runnable() {
                        @Override public void run() { view.setSaved(n, tally); view.markLabelled(f, d, label); }
                    });
                } catch (Exception e) {
                    Log.e(TAG, "Save failed", e);
                    main.post(new Runnable() { @Override public void run() { view.saveFailed(f, d); } });
                    toast("Couldn't save that one. Try again.");
                }
            }
        });
    }

    @Override public void onSend() {
        io.execute(new Runnable() {
            @Override public void run() {
                final boolean ready = store.isLoaded();
                final int n = store.count();
                final String summary = store.summary();
                main.post(new Runnable() {
                    @Override public void run() {
                        if (!ready) { toast("The saved cars haven't been read yet."); return; }
                        if (n == 0) { toast("Nothing saved yet. Tap a car to check its colour first."); return; }
                        new AlertDialog.Builder(SurveyActivity.this)
                                .setTitle("Send the survey?")
                                .setMessage(summary + ".\n\nThe file holds numbers only: your labels, what the app read, the light and colour counts. "
                                        + "No pictures. Whoever you send it to keeps a copy.")
                                .setPositiveButton("Send", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface dlg, int w) { share(); }
                                })
                                .setNegativeButton("Not now", null)
                                .show();
                    }
                });
            }
        });
    }

    private void share() {
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    final File zip = store.zip();
                    main.post(new Runnable() {
                        @Override public void run() {
                            Uri uri = SurveyFiles.uriFor(SurveyActivity.this, zip);
                            Intent send = new Intent(Intent.ACTION_SEND)
                                    .setType("application/zip")
                                    .putExtra(Intent.EXTRA_STREAM, uri)
                                    .putExtra(Intent.EXTRA_SUBJECT, zip.getName())
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(Intent.createChooser(send, "Send the survey data"));
                        }
                    });
                } catch (Exception e) {
                    Log.e(TAG, "Zip failed", e);
                    toast("Couldn't pack the data.");
                }
            }
        });
    }

    /** After a few failures in a row the car finder stops and asks, rather than failing quietly (RR-015). */
    private void askRetry(final int g) {
        if (isFinishing() || !resumed || g != generation || retryDialog != null) return;
        retryDialog = new AlertDialog.Builder(this)
                .setTitle("The car finder stopped working")
                .setMessage("Try again, or close the survey. Your saved cars are kept.")
                .setCancelable(false)
                .setPositiveButton("Try again", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        retryDialog = null;
                        generation++; // a fresh start: failure count and trail begin again
                    }
                })
                .setNegativeButton("Close", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { retryDialog = null; finish(); }
                })
                .show();
    }

    @Override public void onClearAsked() {
        new AlertDialog.Builder(this)
                .setTitle("Delete all saved cars?")
                .setMessage("Only do this after you've sent them.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        io.execute(new Runnable() {
                            @Override public void run() {
                                final boolean ok = store.clear();
                                final int n = store.count();
                                final int[] tally = store.tally();
                                main.post(new Runnable() { @Override public void run() { view.setSaved(n, tally); } });
                                if (!ok) toast("Couldn't delete everything. " + n + " saved cars are still there.");
                            }
                        });
                    }
                })
                .setNegativeButton("Keep", null)
                .show();
    }

    @Override public void onBackPressed() {
        if (frozen) onUnfreeze(); else super.onBackPressed();
    }

    private void toast(final String msg) {
        main.post(new Runnable() { @Override public void run() { Toast.makeText(SurveyActivity.this, msg, Toast.LENGTH_LONG).show(); } });
    }

    private String hex(int bytes) {
        byte[] b = new byte[bytes];
        random.nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x & 0xFF));
        return s.toString();
    }

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }
}
