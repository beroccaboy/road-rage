package app.roadrage.android;

import app.roadrage.core.CarColour;
import app.roadrage.core.ColourClassifier;

/** Checks camera frame conversion: colours survive and each rotation puts the picture upright. */
public final class FrameConverterTest {
    static int failed, passed;
    static void check(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    /** A 64x36 picture: red left half, blue right half, white block in the top-left corner. */
    static int pixel(int x, int y) {
        if (x < 8 && y < 8) return 0xFFF0F0F0;
        return x < 32 ? 0xFFD02030 : 0xFF2050D0;
    }

    static byte[] toNv21(int w, int h) {
        byte[] out = new byte[w * h * 3 / 2];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = pixel(x, y), r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            out[y * w + x] = (byte) clamp((int) (16 + 0.257 * r + 0.504 * g + 0.098 * b));
            if ((x & 1) == 0 && (y & 1) == 0) {
                int i = w * h + (y / 2) * w + x;
                out[i] = (byte) clamp((int) (128 + 0.439 * r - 0.368 * g - 0.071 * b));      // V
                out[i + 1] = (byte) clamp((int) (128 - 0.148 * r - 0.291 * g + 0.439 * b));  // U
            }
        }
        return out;
    }

    static int clamp(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }

    static CarColour at(FrameConverter f, int x, int y) { return ColourClassifier.classifyPixel(f.argb[y * f.outWidth + x]); }

    public static void main(String[] a) {
        int w = 64, h = 36;
        byte[] nv = toNv21(w, h);
        FrameConverter f = new FrameConverter();

        f.convert(nv, w, h, 0, 1);
        check(f.outWidth == 64 && f.outHeight == 36, "size at 0 degrees");
        check(at(f, 2, 2) == CarColour.WHITE, "white top-left at 0, got " + at(f, 2, 2));
        check(at(f, 20, 20) == CarColour.RED, "red left at 0, got " + at(f, 20, 20));
        check(at(f, 50, 20) == CarColour.BLUE, "blue right at 0, got " + at(f, 50, 20));

        f.convert(nv, w, h, 90, 1); // turned clockwise: source top-left goes to top-right
        check(f.outWidth == 36 && f.outHeight == 64, "size at 90 degrees");
        check(at(f, 33, 2) == CarColour.WHITE, "white top-right at 90, got " + at(f, 33, 2));
        check(at(f, 18, 20) == CarColour.RED, "red top at 90");
        check(at(f, 18, 50) == CarColour.BLUE, "blue bottom at 90");

        f.convert(nv, w, h, 180, 1);
        check(at(f, 61, 33) == CarColour.WHITE, "white bottom-right at 180");
        check(at(f, 50, 20) == CarColour.RED, "red right at 180");

        f.convert(nv, w, h, 270, 1); // turned anticlockwise: source top-left goes to bottom-left
        check(at(f, 2, 61) == CarColour.WHITE, "white bottom-left at 270, got " + at(f, 2, 61));
        check(at(f, 18, 50) == CarColour.RED, "red bottom at 270");
        check(at(f, 18, 10) == CarColour.BLUE, "blue top at 270");

        f.convert(nv, w, h, 0, 2);
        check(f.outWidth == 32 && f.outHeight == 18, "half size");
        check(at(f, 10, 10) == CarColour.RED && at(f, 25, 10) == CarColour.BLUE, "half size colours");

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
