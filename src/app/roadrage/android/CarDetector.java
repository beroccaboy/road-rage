package app.roadrage.android;

import android.content.Context;

import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.Tensor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.roadrage.core.Box;
import app.roadrage.core.ColourClassifier;
import app.roadrage.core.Detection;

/**
 * Finds vehicles in a frame with the EfficientDet-Lite model (Apache 2.0) running on the phone
 * through TensorFlow Lite (Apache 2.0). Nothing leaves the phone.
 */
final class CarDetector {
    static final String MODEL_ASSET = "vehicle_detector.tflite";
    // COCO labels as numbered by this model: car, motorcycle, bus, truck.
    private static final int[] VEHICLE_CLASSES = {2, 3, 5, 7};
    static final float MIN_SCORE = 0.40f;
    private static final float MIN_SIZE = 0.025f;

    private final Interpreter interpreter;
    private final int inputSize;
    private final boolean floatInput;
    private final ByteBuffer input;
    private final int maxDetections;
    private int boxesIndex = 0, classesIndex = 1, scoresIndex = 2, countIndex = 3;
    private final float[][][] boxes;
    private final float[][] classes;
    private final float[][] scores;
    private final float[] count = new float[1];

    CarDetector(Context context) throws IOException {
        Interpreter.Options options = new Interpreter.Options();
        options.setNumThreads(4);
        interpreter = new Interpreter(loadModel(context), options);
        Tensor in = interpreter.getInputTensor(0);
        int[] shape = in.shape(); // [1, size, size, 3]
        inputSize = shape[1];
        floatInput = in.dataType() == DataType.FLOAT32;
        input = ByteBuffer.allocateDirect(inputSize * inputSize * 3 * (floatInput ? 4 : 1)).order(ByteOrder.nativeOrder());

        int n = 25;
        int twoDimSeen = 0;
        for (int i = 0; i < interpreter.getOutputTensorCount(); i++) {
            int[] s = interpreter.getOutputTensor(i).shape();
            if (s.length == 3) { boxesIndex = i; n = s[1]; }
            else if (s.length == 1) countIndex = i;
            else if (s.length == 2) { if (twoDimSeen++ == 0) classesIndex = i; else scoresIndex = i; }
        }
        maxDetections = n;
        boxes = new float[1][n][4];
        classes = new float[1][n];
        scores = new float[1][n];
    }

    /** Reads the model into memory. It's stored compressed in the APK to keep the download small. */
    private static ByteBuffer loadModel(Context context) throws IOException {
        InputStream in = context.getAssets().open(MODEL_ASSET);
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(8 << 20);
            byte[] chunk = new byte[64 << 10];
            int n;
            while ((n = in.read(chunk)) > 0) bytes.write(chunk, 0, n);
            byte[] all = bytes.toByteArray();
            ByteBuffer model = ByteBuffer.allocateDirect(all.length).order(ByteOrder.nativeOrder());
            model.put(all);
            model.rewind();
            return model;
        } finally {
            in.close();
        }
    }

    /** Detects vehicles in an upright ARGB image and reads each one's colour. */
    List<Detection> detect(int[] argb, int width, int height) {
        input.rewind();
        for (int y = 0; y < inputSize; y++) {
            int sy = y * height / inputSize;
            for (int x = 0; x < inputSize; x++) {
                int p = argb[sy * width + x * width / inputSize];
                int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
                if (floatInput) {
                    input.putFloat((r - 127.5f) / 127.5f);
                    input.putFloat((g - 127.5f) / 127.5f);
                    input.putFloat((b - 127.5f) / 127.5f);
                } else {
                    input.put((byte) r);
                    input.put((byte) g);
                    input.put((byte) b);
                }
            }
        }
        input.rewind();
        Map<Integer, Object> outputs = new HashMap<>();
        outputs.put(boxesIndex, boxes);
        outputs.put(classesIndex, classes);
        outputs.put(scoresIndex, scores);
        outputs.put(countIndex, count);
        interpreter.runForMultipleInputsOutputs(new Object[]{input}, outputs);

        float[] cls = classes[0], scr = scores[0];
        // If the two lists came the other way round, the one with values above 1 is the class list.
        boolean swapped = false;
        for (int i = 0; i < maxDetections; i++) if (scr[i] > 1.0001f) { swapped = true; break; }
        if (swapped) { float[] t = cls; cls = scr; scr = t; }

        ColourClassifier.Light light = ColourClassifier.light(argb, width, height);
        int found = Math.min(maxDetections, Math.max(0, Math.round(count[0])));
        List<Detection> raw = new ArrayList<>();
        for (int i = 0; i < found; i++) {
            if (scr[i] < MIN_SCORE || !isVehicle(Math.round(cls[i]))) continue;
            float[] b = boxes[0][i]; // ymin, xmin, ymax, xmax
            Box box = new Box(clamp01(b[1]), clamp01(b[0]), clamp01(b[3]), clamp01(b[2]));
            if (box.width() < MIN_SIZE || box.height() < MIN_SIZE) continue;
            ColourClassifier.Result colour = ColourClassifier.classifyBox(argb, width, height, box, light);
            raw.add(new Detection(box, scr[i] * (0.5f + 0.5f * colour.share), scr[i], colour.colour, colour.also));
        }
        return suppressOverlaps(raw);
    }

    /** The model sometimes reports one vehicle as both a car and a truck; keep the stronger one. */
    static List<Detection> suppressOverlaps(List<Detection> in) {
        List<Detection> out = new ArrayList<>();
        boolean[] dropped = new boolean[in.size()];
        for (int i = 0; i < in.size(); i++) {
            if (dropped[i]) continue;
            Detection best = in.get(i);
            for (int j = i + 1; j < in.size(); j++) {
                if (dropped[j]) continue;
                if (Box.iou(best.box, in.get(j).box) > 0.6f) {
                    if (in.get(j).score > best.score) best = in.get(j);
                    dropped[j] = true;
                }
            }
            out.add(best);
        }
        return out;
    }

    private static boolean isVehicle(int c) {
        for (int v : VEHICLE_CLASSES) if (v == c) return true;
        return false;
    }

    private static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }

    void close() { interpreter.close(); }
}
