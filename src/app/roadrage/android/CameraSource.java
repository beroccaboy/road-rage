package app.roadrage.android;

import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;

import java.util.List;

/**
 * The back camera, shown on a TextureView, with preview frames handed to a listener.
 * Uses the long-standing android.hardware.Camera API because it works on every phone
 * from Android 7 up without extra libraries. Frames are never recorded or saved.
 */
@SuppressWarnings("deprecation")
final class CameraSource {
    interface FrameListener {
        /** Called on the camera thread. Call done() when finished with the data. */
        void onFrame(byte[] nv21, int width, int height, int rotation, Runnable done);
    }

    private static final String TAG = "RoadRage";
    private HandlerThread thread;
    private Handler handler;
    private Camera camera;
    private int previewWidth, previewHeight, rotation;

    int previewWidth() { return previewWidth; }
    int previewHeight() { return previewHeight; }
    int rotation() { return rotation; }

    private volatile String exposure = "", whiteBalance = "";
    /** The exposure compensation set on the camera, in EV (a setting, not a measurement), or "". */
    String exposure() { return exposure; }
    /** The camera's white-balance mode, such as "auto", or "". */
    String whiteBalance() { return whiteBalance; }

    interface OpenCallback { void onOpened(boolean ok); }

    void open(final SurfaceTexture texture, final int displayRotation, final FrameListener listener, final OpenCallback callback) {
        thread = new HandlerThread("camera");
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.post(new Runnable() {
            @Override public void run() {
                boolean ok = openOnThread(texture, displayRotation, listener);
                callback.onOpened(ok);
            }
        });
    }

    private boolean openOnThread(SurfaceTexture texture, int displayRotation, final FrameListener listener) {
        try {
            int id = -1;
            Camera.CameraInfo info = new Camera.CameraInfo();
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) { id = i; break; }
            }
            if (id < 0) return false;
            Camera.getCameraInfo(id, info);
            camera = Camera.open(id);
            int degrees;
            switch (displayRotation) {
                case Surface.ROTATION_90: degrees = 90; break;
                case Surface.ROTATION_180: degrees = 180; break;
                case Surface.ROTATION_270: degrees = 270; break;
                default: degrees = 0;
            }
            rotation = (info.orientation - degrees + 360) % 360;
            camera.setDisplayOrientation(rotation);

            Camera.Parameters p = camera.getParameters();
            Camera.Size best = choosePreviewSize(p.getSupportedPreviewSizes());
            p.setPreviewSize(best.width, best.height);
            List<String> focus = p.getSupportedFocusModes();
            if (focus != null && focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
            }
            camera.setParameters(p);
            try {
                Camera.Parameters now = camera.getParameters();
                exposure = String.format(java.util.Locale.ROOT, "%+.2f", now.getExposureCompensation() * now.getExposureCompensationStep());
                String wb = now.getWhiteBalance();
                whiteBalance = wb == null ? "" : wb;
            } catch (RuntimeException ignored) { }
            previewWidth = best.width;
            previewHeight = best.height;

            final Handler cameraHandler = new Handler(android.os.Looper.myLooper());
            int bufferSize = previewWidth * previewHeight * 3 / 2;
            for (int i = 0; i < 3; i++) camera.addCallbackBuffer(new byte[bufferSize]);
            camera.setPreviewCallbackWithBuffer(new Camera.PreviewCallback() {
                @Override public void onPreviewFrame(final byte[] data, final Camera cam) {
                    if (data == null) return;
                    listener.onFrame(data, previewWidth, previewHeight, rotation, new Runnable() {
                        private final java.util.concurrent.atomic.AtomicBoolean returned = new java.util.concurrent.atomic.AtomicBoolean();
                        @Override public void run() {
                            if (!returned.compareAndSet(false, true)) return; // each buffer goes back once

                            // done() may be called from the detect thread: hand the buffer back on the
                            // camera thread, so it can't race with the camera being released.
                            cameraHandler.post(new Runnable() {
                                @Override public void run() {
                                    Camera c = camera;
                                    if (c != null) {
                                        try { c.addCallbackBuffer(data); } catch (RuntimeException ignored) { }
                                    }
                                }
                            });
                        }
                    });
                }
            });
            camera.setPreviewTexture(texture);
            camera.startPreview();
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Camera failed to open", e);
            releaseOnThread();
            return false;
        }
    }

    /** Picks a preview size near 1280x720, wide like the landscape screen. */
    private static Camera.Size choosePreviewSize(List<Camera.Size> sizes) {
        Camera.Size best = sizes.get(0);
        double bestScore = Double.MAX_VALUE;
        for (Camera.Size s : sizes) {
            double aspect = (double) Math.max(s.width, s.height) / Math.min(s.width, s.height);
            double score = Math.abs(aspect - 16.0 / 9.0) * 4 + Math.abs(s.width * s.height - 1280 * 720) / (1280.0 * 720.0);
            if (score < bestScore) { bestScore = score; best = s; }
        }
        return best;
    }

    void close() {
        if (handler == null) return;
        final HandlerThread t = thread;
        handler.post(new Runnable() {
            @Override public void run() {
                releaseOnThread();
                t.quitSafely();
            }
        });
        handler = null;
        thread = null;
    }

    private void releaseOnThread() {
        Camera c = camera;
        camera = null;
        if (c != null) {
            try {
                c.setPreviewCallbackWithBuffer(null);
                c.stopPreview();
            } catch (RuntimeException ignored) { }
            c.release();
        }
    }
}
