package app.roadrage.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.util.Collections;
import java.util.List;
import java.util.Random;

import app.roadrage.core.Badge;
import app.roadrage.core.CarColour;
import app.roadrage.core.Detection;
import app.roadrage.core.Game;
import app.roadrage.core.TapResult;
import app.roadrage.core.SessionFailure;
import app.roadrage.core.Track;
import app.roadrage.core.Tracker;

/** One game, played with the camera or with pretend traffic. */
public final class GameActivity extends Activity implements GameView.State, GameView.Listener {
    static final String EXTRA_DEMO = "demo";
    private static final String TAG = "RoadRage";
    private static final int CAMERA_REQUEST = 1;

    private final Object lock = new Object();
    private final Tracker tracker = new Tracker();
    private final Game game = new Game(new Random());
    private List<Track> tracks = Collections.emptyList();
    private final Handler main = new Handler(Looper.getMainLooper());

    private boolean demoMode;
    private DemoTraffic demo;
    private Collection collection;
    private Sfx sfx;
    private int collectionTotal;
    private GameView gameView;
    private TextureView textureView;
    private CameraSource camera;
    private HandlerThread detectThread;
    private Handler detectHandler;
    private CarDetector detector;
    private volatile boolean detectorBusy;
    /** Set only when the activity is destroyed: no more detection at all. */
    private volatile boolean detectorFailed;
    /** Which session, if any, lost car spotting; older sessions' failures are ignored (RR-015). */
    private final SessionFailure failure = new SessionFailure();
    private final FrameConverter converter = new FrameConverter();
    private volatile boolean finishing;
    /** True while the "end this trip?" card is up: the round stays paused (RR-011). */
    private volatile boolean holdPause;
    private boolean everStarted;
    /** Whether the permission question has been put this visit; asking again needs a tap. */
    private boolean permissionAsked;
    private AlertDialog cameraDialog;
    private boolean resumed;
    /**
     * Changes on every pause and resume. Camera frames, detector results and demo steps carry
     * the session they started in, and anything from an old session is dropped, so nothing
     * from before a pause can come back after it.
     */
    private volatile int session;
    /** Back handling for Android 16 and later; null on older versions, where onBackPressed is used. */
    private BackGesture backGesture;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        demoMode = getIntent().getBooleanExtra(EXTRA_DEMO, false);
        if (!demoMode) {
            // The camera picture shows real streets: keep it out of screenshots, screen
            // recordings and the recent-apps preview.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        Ui.hideSystemBars(this);
        collection = new Collection(this);
        collectionTotal = collection.total();
        sfx = new Sfx(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        if (!demoMode) {
            textureView = new TextureView(this);
            root.addView(textureView, new FrameLayout.LayoutParams(-1, -1));
        } else {
            demo = new DemoTraffic();
        }
        gameView = new GameView(this);
        gameView.setState(this, this);
        root.addView(gameView, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        backGesture = BackGesture.register(this, new Runnable() {
            @Override public void run() { handleBack(); }
        });

        detectThread = new HandlerThread("detect");
        detectThread.start();
        detectHandler = new Handler(detectThread.getLooper());

        // The round clock waits for the first cars to be looked at, so time spent on the
        // permission question or a slow camera start doesn't count.
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) { game.start(now); game.pause(now); }
        gameView.showMessage(demoMode
                ? "Tap the middle of a car that matches the colour"
                : "Point at the traffic and tap the middle of a matching car", 4000);
    }

    @Override protected void onResume() {
        super.onResume();
        Ui.hideSystemBars(this);
        resumed = true;
        int s;
        synchronized (lock) { s = ++session; }
        gameView.start();
        if (finishing) return; // the trip is over: the camera and pretend traffic stay off (RR-010)
        if (demoMode) {
            detectHandler.post(new DemoLoop(s));
        } else if (hasCameraPermission()) {
            dismissCameraDialog();
            startCamera();
        } else if (cameraDialog == null) {
            if (!permissionAsked) askForCamera(); else showCameraProblem(false);
        }
        main.post(clockTick);
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        gameView.stop();
        main.removeCallbacks(clockTick);
        if (camera != null) { camera.close(); camera = null; }
        synchronized (lock) {
            session++; // drops frames, results and demo steps still on their way
            tracker.clear();
            tracks = Collections.emptyList();
            game.pause(SystemClock.elapsedRealtime());
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (backGesture != null) { backGesture.unregister(); backGesture = null; }
        dismissCameraDialog();
        sfx.release();
        // The detector is made, used and closed only on the detect thread. This runs after any
        // frame already queued, and frames queued after it see detectorFailed and stop.
        detectHandler.post(new Runnable() {
            @Override public void run() {
                detectorFailed = true;
                if (detector != null) { detector.close(); detector = null; }
            }
        });
        detectThread.quitSafely();
    }

    private boolean hasCameraPermission() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void dismissCameraDialog() {
        if (cameraDialog != null) { cameraDialog.dismiss(); cameraDialog = null; }
    }

    /** Says why the camera is needed before Android asks, so a family can decide. */
    private void askForCamera() {
        cameraDialog = new AlertDialog.Builder(this)
                .setTitle("Road Rage uses the camera")
                .setMessage("It spots cars and their colours on this phone. Camera pictures aren't saved or sent. Your scores and garage are kept on this phone.")
                .setPositiveButton("Turn on camera", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { cameraDialog = null; requestCamera(); }
                })
                .setNeutralButton("Play the demo", playDemo)
                .setNegativeButton("Back", goBack)
                .setCancelable(false)
                .show();
    }

    private void requestCamera() {
        if (Build.VERSION.SDK_INT < 23) return;
        permissionAsked = true;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST);
    }

    private final DialogInterface.OnClickListener playDemo = new DialogInterface.OnClickListener() {
        @Override public void onClick(DialogInterface d, int w) {
            cameraDialog = null;
            startActivity(new android.content.Intent(GameActivity.this, GameActivity.class).putExtra(EXTRA_DEMO, true));
            finish();
        }
    };

    private final DialogInterface.OnClickListener goBack = new DialogInterface.OnClickListener() {
        @Override public void onClick(DialogInterface d, int w) { cameraDialog = null; finish(); }
    };

    /** The camera can't be used: no permission, or it wouldn't start. Offers a retry, the demo or back. */
    private void showCameraProblem(final boolean cameraFailed) {
        if (cameraDialog != null || isFinishing() || !resumed || finishing) return;
        boolean canAsk = Build.VERSION.SDK_INT >= 23 && shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
        final boolean openSettings = !cameraFailed && !canAsk;
        String message = cameraFailed
                ? "The camera couldn't start. Another app may be using it, or this phone has no back camera."
                : openSettings
                ? "The camera is turned off for Road Rage. You can turn it on in the app's settings, under Permissions."
                : "Road Rage spots cars with the camera. Camera pictures stay on this phone and aren't saved.";
        cameraDialog = new AlertDialog.Builder(this)
                .setTitle(cameraFailed ? "The camera didn't start" : "The camera is needed")
                .setMessage(message + " You can also play the demo with pretend traffic.")
                .setPositiveButton(openSettings ? "Open settings" : "Try again", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        cameraDialog = null;
                        if (cameraFailed) startCamera();
                        else if (openSettings) openAppSettings();
                        else requestCamera();
                    }
                })
                .setNeutralButton("Play the demo", playDemo)
                .setNegativeButton("Back", goBack)
                .setCancelable(false)
                .show();
    }

    private void openAppSettings() {
        try {
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", getPackageName(), null)));
        } catch (RuntimeException e) {
            Log.w(TAG, "No app settings screen", e);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code != CAMERA_REQUEST || finishing) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            if (resumed) startCamera(); // otherwise onResume starts it
        } else {
            // This can arrive just before onResume; show the choices once we're back on screen.
            main.post(new Runnable() {
                @Override public void run() { if (!hasCameraPermission()) showCameraProblem(false); }
            });
        }
    }

    // ----- Camera mode -----

    private void startCamera() {
        if (camera != null || !resumed || finishing) return;
        if (textureView.isAvailable()) {
            openCamera(textureView.getSurfaceTexture());
        } else {
            textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { if (resumed && !finishing) openCamera(s); }
                @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { fitPreview(); }
                @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
                @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
            });
        }
    }

    @SuppressWarnings("deprecation")
    private void openCamera(SurfaceTexture texture) {
        if (camera != null || !resumed || finishing || isFinishing() || !hasCameraPermission()) return;
        final int s = session;
        camera = new CameraSource();
        final CameraSource cam = camera;
        int displayRotation = getWindowManager().getDefaultDisplay().getRotation();
        cam.open(texture, displayRotation, frameListener(s), new CameraSource.OpenCallback() {
            @Override public void onOpened(final boolean ok) {
                main.post(new Runnable() {
                    @Override public void run() {
                        if (cam != camera) { if (!ok) cam.close(); return; } // paused meanwhile
                        if (!ok) {
                            cam.close();
                            camera = null;
                            showCameraProblem(true);
                            return;
                        }
                        fitPreview();
                    }
                });
            }
        });
    }

    /** Crops the camera picture to fill the screen without stretching, and lines the game up with it. */
    private void fitPreview() {
        if (camera == null || camera.previewWidth() == 0) return;
        boolean swap = camera.rotation() == 90 || camera.rotation() == 270;
        int imgW = swap ? camera.previewHeight() : camera.previewWidth();
        int imgH = swap ? camera.previewWidth() : camera.previewHeight();
        gameView.setImageSize(imgW, imgH);
        float vw = textureView.getWidth(), vh = textureView.getHeight();
        if (vw <= 0 || vh <= 0) return;
        float[] d = gameView.displayRect();
        Matrix m = new Matrix();
        m.setScale(d[2] / vw, d[3] / vh, vw / 2f, vh / 2f);
        textureView.setTransform(m);
    }

    private CameraSource.FrameListener frameListener(final int s) {
        return new CameraSource.FrameListener() {
            @Override public void onFrame(final byte[] nv21, final int width, final int height, final int rotation, final Runnable done) {
                if (detectorBusy || detectorFailed || s != session || failure.blocks(s)) { done.run(); return; }
                detectorBusy = true;
                detectHandler.post(new Runnable() {
                    @Override public void run() {
                        try {
                            if (detectorFailed || s != session || failure.blocks(s)) return;
                            try {
                                int step = Math.max(1, Math.max(width, height) / 640);
                                converter.convert(nv21, width, height, rotation, step);
                            } finally {
                                done.run(); // the camera's buffer goes back exactly once
                            }
                            if (detector == null) detector = new CarDetector(GameActivity.this);
                            List<Detection> found = detector.detect(converter.argb, converter.outWidth, converter.outHeight);
                            onDetections(found, s);
                        } catch (Throwable t) {
                            Log.e(TAG, "Detection failed", t);
                            // The detector is only made, used and closed on this thread: throw the
                            // failed one away so the next frame starts a fresh one (RR-015).
                            if (detector != null) {
                                try { detector.close(); } catch (Throwable ignored) { }
                                detector = null;
                            }
                            boolean current;
                            synchronized (lock) { current = failure.record(s, session); }
                            if (current) onDetectorFailed(s); // a failure from an older session is dropped
                        } finally {
                            detectorBusy = false;
                        }
                    }
                });
            }
        };
    }

    /**
     * Car spotting broke in the current session (RR-015): stop the camera and offer a retry, the
     * demo or back. Rechecks the session here, so an old failure never shows over a new game.
     */
    private void onDetectorFailed(final int s) {
        main.post(new Runnable() {
            @Override public void run() {
                if (s != session || !failure.blocks(s) || finishing || !resumed || isFinishing()) return;
                if (camera != null) { camera.close(); camera = null; }
                synchronized (lock) {
                    tracker.clear();
                    tracks = Collections.emptyList();
                    game.pause(SystemClock.elapsedRealtime());
                }
                if (cameraDialog != null) return;
                cameraDialog = new AlertDialog.Builder(GameActivity.this)
                        .setTitle("Car spotting stopped")
                        .setMessage("Something went wrong while spotting cars. You can try again, or play the demo with pretend traffic.")
                        .setPositiveButton("Try again", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                cameraDialog = null;
                                failure.clear();
                                startCamera();
                            }
                        })
                        .setNeutralButton("Play the demo", playDemo)
                        .setNegativeButton("Back", goBack)
                        .setCancelable(false)
                        .show();
            }
        });
    }

    // ----- Demo mode -----

    /** Moves the pretend traffic on, for one session only. */
    private final class DemoLoop implements Runnable {
        private final int s;
        DemoLoop(int s) { this.s = s; }
        @Override public void run() {
            if (s != session) return;
            long now = SystemClock.elapsedRealtime();
            List<Detection> found;
            synchronized (lock) {
                demo.step(now);
                found = demo.detections();
            }
            onDetections(found, s);
            if (s == session) detectHandler.postDelayed(this, 66);
        }
    }

    // ----- Shared -----

    private void onDetections(List<Detection> found, int s) {
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            if (s != session) return; // from before a pause
            if (game.isPaused() && !finishing && !holdPause) {
                game.resume(now); // the first cars of this visit: the clock starts
                if (!everStarted) sfx.play(Sfx.NEW_TARGET);
                everStarted = true;
            }
            for (Track t : tracker.update(found, now)) game.onSighting(t, now);
            tracks = tracker.snapshot();
        }
    }

    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            boolean timedOut;
            CarColour next;
            synchronized (lock) {
                timedOut = game.tick(SystemClock.elapsedRealtime());
                next = game.target();
            }
            if (timedOut) showTimeUp(next);
            main.postDelayed(this, 250);
        }
    };

    private void showTimeUp(CarColour next) {
        sfx.play(Sfx.TIME_UP);
        gameView.showMessage("Time's up! Now find a " + next.label.toLowerCase() + " car", 2500);
    }

    @Override public void onTapImage(float nx, float ny) {
        TapResult r;
        CarColour next;
        synchronized (lock) {
            r = game.tap(nx, ny, tracks, SystemClock.elapsedRealtime());
            next = game.target();
        }
        if (r.roundExpired && r.kind != TapResult.Kind.CAUGHT) { showTimeUp(next); return; }
        switch (r.kind) {
            case CAUGHT: {
                collection.addCatch(r.colour);
                collectionTotal++;
                for (Badge b : r.newBadges) collection.addBadge(b);
                gameView.addCapture(r.track, r.golden ? null : r.colour, r.points, nx, ny);
                gameView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                sfx.play(r.golden || r.bingoLines > 0 || r.bingoFull ? Sfx.GOLDEN : Sfx.CATCH);
                if (!r.newBadges.isEmpty()) {
                    main.postDelayed(new Runnable() {
                        @Override public void run() { if (resumed) sfx.play(Sfx.BADGE); }
                    }, 550);
                }
                String m;
                if (r.bingoFull) m = "FULL HOUSE! +" + (r.points - r.bingoBonus) + " for the car, +" + r.bingoBonus + " bonus";
                else if (r.bingoLines > 0) m = "BINGO! +" + (r.points - r.bingoBonus) + " for the car, +" + r.bingoBonus + " bingo bonus";
                else if (r.golden) m = "You caught a GOLDEN car!";
                else m = "Caught a " + r.colour.label.toLowerCase() + " car! Next: " + next.label.toLowerCase();
                gameView.showMessage(m, 2500);
                if (!r.newBadges.isEmpty()) gameView.showBadge(r.newBadges.get(r.newBadges.size() - 1));
                break;
            }
            case NOT_CENTRED:
                sfx.play(Sfx.MISS);
                gameView.addRipple(nx, ny);
                gameView.showMessage("So close! Aim for the middle of the car", 1800);
                break;
            case WRONG_COLOUR:
                sfx.play(Sfx.WRONG);
                gameView.addRipple(nx, ny);
                gameView.showMessage("That one looks " + r.colour.label.toLowerCase() + ". Find a " + next.label.toLowerCase() + " car", 2000);
                break;
            case ALREADY_CAUGHT:
                gameView.showMessage("Already in your collection", 1500);
                break;
            case MISSED:
                sfx.play(Sfx.MISS);
                gameView.addRipple(nx, ny);
                break;
            default:
                break;
        }
    }

    /** The close button or Back: pause and ask, with Keep playing first (RR-011). */
    @Override public void onClosePressed() {
        if (finishing || gameView.isConfirming()) return;
        holdPause = true;
        synchronized (lock) { game.pause(SystemClock.elapsedRealtime()); }
        sfx.play(Sfx.TAP);
        gameView.showConfirm();
    }

    @Override public void onConfirmChoice(boolean endTrip) {
        sfx.play(Sfx.TAP);
        if (endTrip) { endGame(); return; }
        holdPause = false; // the next cars seen start the clock again
    }

    @Override public void onBackPressed() { handleBack(); }

    /** Back button or gesture: on Android 16+ this comes through BackGesture, before that through onBackPressed. */
    private void handleBack() {
        if (finishing) finish();
        else if (gameView.isConfirming()) { gameView.hideConfirm(); onConfirmChoice(false); }
        else onClosePressed();
    }

    /**
     * Ends all looking at the street: closes the camera, drops frames and results still on their
     * way, and stops the pretend traffic. Used when the trip ends (RR-010).
     */
    private void stopCapture() {
        dismissCameraDialog();
        if (camera != null) { camera.close(); camera = null; }
        synchronized (lock) {
            session++;
            tracker.clear();
            tracks = Collections.emptyList();
        }
        main.removeCallbacks(clockTick);
        if (textureView != null) textureView.setVisibility(View.INVISIBLE);
    }

    @Override public void onCountdownTick(int secondsLeft) { sfx.play(Sfx.TICK); }

    @Override public void onResultsChoice(boolean playAgain) {
        sfx.play(Sfx.TAP);
        if (playAgain) {
            startActivity(new android.content.Intent(this, GameActivity.class).putExtra(EXTRA_DEMO, demoMode));
            overridePendingTransition(0, 0);
        }
        finish();
    }

    private void endGame() {
        if (finishing) return;
        finishing = true;
        holdPause = false;
        stopCapture();
        int score, catches, best;
        java.util.Set<Badge> earned;
        synchronized (lock) {
            game.stop();
            score = game.score();
            catches = game.catches();
            best = game.bestStreak();
            earned = game.badges();
        }
        boolean record = collection.offerScore(score);
        GameView.Results r = new GameView.Results();
        r.score = score;
        r.catches = catches;
        r.bestStreak = best;
        r.bestScore = collection.bestScore();
        r.record = record;
        r.badges.addAll(earned);
        if (record || !earned.isEmpty()) sfx.play(Sfx.BADGE);
        gameView.showResults(r);
    }

    @Override public Object lock() { return lock; }
    @Override public Game game() { return game; }
    @Override public List<Track> tracks() { return tracks; }
    @Override public DemoTraffic demo() { return demo; }
    @Override public int collectionTotal() { return collectionTotal; }
}
