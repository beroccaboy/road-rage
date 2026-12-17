package app.roadrage.core;

/**
 * Works out a car's body colour from the pixels in the middle of its box.
 * Each pixel votes for a colour. Saturated pixels count more, because glass, tyres
 * and shadows are dark or grey while the paint is what carries the colour.
 */
public final class ColourClassifier {

    public static final class Result {
        public final CarColour colour;
        /** Share of the weighted vote that the winning colour got, 0..1. */
        public final float share;
        Result(CarColour colour, float share) { this.colour = colour; this.share = share; }
    }

    private ColourClassifier() {}

    /** The white cut for a bright, sunny scene. */
    public static final float BRIGHT_WHITE_CUT = 0.80f;
    /** The lowest white cut, for a dull scene. Below this a pale pixel is grey whatever the light. */
    public static final float DULL_WHITE_CUT = 0.55f;
    /** How far above the scene's middle brightness a pale car must be to count as white. */
    static final float WHITE_OVER_SCENE = 1.25f;

    /**
     * How bright the whole scene is, 0..1: the middle brightness of a coarse grid over the frame.
     * Under grey skies a white car's sides are much dimmer than in sun, but so is everything else,
     * so white is judged against the scene rather than against a fixed level.
     */
    public static float sceneLight(int[] image, int width, int height) {
        if (width <= 0 || height <= 0) return 1f;
        final int cols = 32, rows = 24;
        int[] hist = new int[256];
        int n = 0;
        for (int j = 0; j < rows; j++) {
            int y = Math.min(height - 1, (int) ((j + 0.5f) * height / rows));
            for (int i = 0; i < cols; i++) {
                int x = Math.min(width - 1, (int) ((i + 0.5f) * width / cols));
                int p = image[y * width + x];
                int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
                hist[Math.max(r, Math.max(g, b))]++;
                n++;
            }
        }
        int half = n / 2, seen = 0;
        for (int v = 0; v < 256; v++) {
            seen += hist[v];
            if (seen > half) return v / 255f;
        }
        return 1f;
    }

    /** Brightness above which a pale pixel counts as white, for a scene of the given light. */
    public static float whiteCut(float sceneLight) {
        float cut = sceneLight * WHITE_OVER_SCENE;
        return cut < DULL_WHITE_CUT ? DULL_WHITE_CUT : (cut > BRIGHT_WHITE_CUT ? BRIGHT_WHITE_CUT : cut);
    }

    /** Classifies one pixel (0xAARRGGBB, alpha ignored), as in a bright scene. */
    public static CarColour classifyPixel(int argb) { return classifyPixel(argb, BRIGHT_WHITE_CUT); }

    /** Classifies one pixel; pale pixels brighter than whiteCut are white. */
    public static CarColour classifyPixel(int argb, float whiteCut) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        float v = max / 255f;
        float s = max == 0 ? 0f : (max - min) / (float) max;
        if (v < 0.20f) return CarColour.BLACK;
        if (s < 0.20f || (max - min) < 28) {
            if (v > whiteCut) return CarColour.WHITE; // white and off-white, in this light
            if (v > 0.28f) return CarColour.GREY;  // silver and grey are one colour
            return CarColour.BLACK;
        }
        float h = hue(r, g, b, max, min);
        if (h < 12f || h >= 340f) return CarColour.RED;
        if (h < 40f) return v < 0.60f ? CarColour.BROWN : CarColour.ORANGE;
        if (h < 68f) return v < 0.50f ? CarColour.BROWN : CarColour.YELLOW;
        if (h < 165f) return CarColour.GREEN;
        if (h < 255f) return CarColour.BLUE;
        return CarColour.PURPLE;
    }

    /** Hue in degrees 0..360. */
    static float hue(int r, int g, int b, int max, int min) {
        float d = max - min;
        if (d == 0) return 0f;
        float h;
        if (max == r) h = 60f * (((g - b) / d) % 6f);
        else if (max == g) h = 60f * (((b - r) / d) + 2f);
        else h = 60f * (((r - g) / d) + 4f);
        if (h < 0) h += 360f;
        return h;
    }

    static float weight(CarColour c) {
        switch (c) {
            case BLACK: return 0.7f;   // windows, tyres and shadows are dark too
            case WHITE: case GREY: return 1.0f;
            default: return 2.0f;      // saturated paint is the strongest clue
        }
    }

    /** Classifies a set of pixels; count is how many entries of pixels to use. */
    public static Result classify(int[] pixels, int count) { return classify(pixels, count, BRIGHT_WHITE_CUT); }

    /** Classifies a set of pixels with the given white cut. */
    public static Result classify(int[] pixels, int count, float whiteCut) {
        float[] votes = new float[CarColour.values().length];
        float total = 0f;
        for (int i = 0; i < count; i++) {
            CarColour c = classifyPixel(pixels[i], whiteCut);
            float w = weight(c);
            votes[c.ordinal()] += w;
            total += w;
        }
        int best = 0;
        for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
        float share = total == 0 ? 0f : votes[best] / total;
        return new Result(CarColour.values()[best], share);
    }

    /**
     * Samples the body area of a box in an upright image and classifies it.
     * The box is in normalised 0..1 coordinates. The middle band of the box is used,
     * which skips most of the road, sky and roof glass.
     */
    public static Result classifyBox(int[] image, int width, int height, Box box) {
        return classifyBox(image, width, height, box, whiteCut(sceneLight(image, width, height)));
    }

    /** As above, with the white cut already worked out once for the frame. */
    public static Result classifyBox(int[] image, int width, int height, Box box, float whiteCut) {
        int x0 = clamp((int) ((box.left + box.width() * 0.20f) * width), 0, width - 1);
        int x1 = clamp((int) ((box.right - box.width() * 0.20f) * width), 0, width - 1);
        int y0 = clamp((int) ((box.top + box.height() * 0.35f) * height), 0, height - 1);
        int y1 = clamp((int) ((box.bottom - box.height() * 0.15f) * height), 0, height - 1);
        if (x1 <= x0 || y1 <= y0) return new Result(CarColour.GREY, 0f);
        int stepX = Math.max(1, (x1 - x0) / 24);
        int stepY = Math.max(1, (y1 - y0) / 16);
        int[] sample = new int[((x1 - x0) / stepX + 1) * ((y1 - y0) / stepY + 1)];
        int n = 0;
        for (int y = y0; y <= y1; y += stepY) {
            for (int x = x0; x <= x1; x += stepX) {
                if (n < sample.length) sample[n++] = image[y * width + x];
            }
        }
        return classify(sample, n, whiteCut);
    }

    private static int clamp(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
