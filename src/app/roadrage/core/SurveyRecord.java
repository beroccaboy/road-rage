package app.roadrage.core;

import java.util.Locale;

/**
 * One car labelled in the colour survey: what the app read, what the person says it really is,
 * the frame's light, and the body pixels the classifier used. Pictures are kept separately,
 * shrunk so small that number plates can't be read.
 */
public final class SurveyRecord {
    /** Shrunk pictures are at most this wide, so plates are a few unreadable pixels. */
    public static final int FRAME_THUMB_WIDTH = 160;
    public static final int CAR_THUMB_WIDTH = 64;

    public int id;
    public String time = "";
    public String frame = "";
    public int frameWidth, frameHeight;
    public CarColour label;           // null means "not sure"
    public CarColour app;
    public CarColour[] also = ColourClassifier.NONE;
    public float share, score;
    public ColourClassifier.Light light;
    public Box box;
    public int[] band = new int[0];
    public String device = "", version = "";

    public String toJson() {
        StringBuilder b = new StringBuilder(256 + band.length * 7);
        b.append("{\"id\":").append(id)
                .append(",\"time\":\"").append(esc(time)).append('"')
                .append(",\"frame\":\"").append(esc(frame)).append('"')
                .append(",\"frameW\":").append(frameWidth).append(",\"frameH\":").append(frameHeight)
                .append(",\"label\":").append(label == null ? "null" : "\"" + label.name() + "\"")
                .append(",\"app\":\"").append(app == null ? "" : app.name()).append('"')
                .append(",\"also\":[");
        for (int i = 0; i < also.length; i++) b.append(i == 0 ? "" : ",").append('"').append(also[i].name()).append('"');
        b.append("],\"share\":").append(f(share)).append(",\"score\":").append(f(score));
        if (light != null) {
            b.append(",\"level\":").append(f(light.level)).append(",\"contrast\":").append(f(light.contrast))
                    .append(",\"whiteCut\":").append(f(light.whiteCut)).append(",\"sunny\":").append(light.sunny);
        }
        if (box != null) {
            b.append(",\"box\":[").append(f(box.left)).append(',').append(f(box.top)).append(',')
                    .append(f(box.right)).append(',').append(f(box.bottom)).append(']');
        }
        b.append(",\"device\":\"").append(esc(device)).append("\",\"version\":\"").append(esc(version)).append('"');
        b.append(",\"band\":\"");
        for (int i = 0; i < band.length; i++) {
            if (i > 0) b.append(',');
            b.append(String.format(Locale.ROOT, "%06x", band[i] & 0xFFFFFF));
        }
        return b.append("\"}").toString();
    }

    private static String f(float v) { return String.format(Locale.ROOT, "%.4f", v); }

    private static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }

    /**
     * Shrinks part of an ARGB image by averaging blocks of pixels, so it is at most maxWidth wide.
     * Averaging, not picking pixels, keeps the colour true and blurs fine detail like plates.
     * Returns {width, height, pixels...}.
     */
    public static int[] shrink(int[] image, int width, int height, int x0, int y0, int x1, int y1, int maxWidth) {
        x0 = Math.max(0, x0); y0 = Math.max(0, y0);
        x1 = Math.min(width, x1); y1 = Math.min(height, y1);
        int w = x1 - x0, h = y1 - y0;
        if (w <= 0 || h <= 0) return new int[]{0, 0};
        int ow = Math.max(1, Math.min(maxWidth, w));
        int oh = Math.max(1, Math.round(h * ow / (float) w));
        int[] out = new int[2 + ow * oh];
        out[0] = ow; out[1] = oh;
        for (int oy = 0; oy < oh; oy++) {
            int sy0 = y0 + oy * h / oh, sy1 = Math.max(sy0 + 1, y0 + (oy + 1) * h / oh);
            for (int ox = 0; ox < ow; ox++) {
                int sx0 = x0 + ox * w / ow, sx1 = Math.max(sx0 + 1, x0 + (ox + 1) * w / ow);
                long r = 0, g = 0, bl = 0; int n = 0;
                for (int y = sy0; y < sy1; y++)
                    for (int x = sx0; x < sx1; x++) {
                        int p = image[y * width + x];
                        r += (p >> 16) & 0xFF; g += (p >> 8) & 0xFF; bl += p & 0xFF; n++;
                    }
                out[2 + oy * ow + ox] = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (bl / n);
            }
        }
        return out;
    }
}
