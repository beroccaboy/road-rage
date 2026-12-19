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
        /**
         * Other colours the car could also be when the game isn't sure: the other pale colour or
         * Blue in hard sun, and in any light a colour that came close to winning (CLOSE_SHARE).
         * The other pale colour (silver and white look alike to the camera), and Blue when the
         * sky-tint correction is what turned a Blue reading pale. Empty otherwise.
         */
        public final CarColour[] also;
        Result(CarColour colour, float share) { this(colour, share, NONE); }
        Result(CarColour colour, float share, CarColour[] also) { this.colour = colour; this.share = share; this.also = also; }

        public boolean couldAlsoBe(CarColour c) {
            for (CarColour a : also) if (a == c) return true;
            return false;
        }
    }

    static final CarColour[] NONE = new CarColour[0];

    /** The light in one camera frame, worked out once and used for every car in it. */
    public static final class Light {
        /** Middle brightness of the scene, 0..1. */
        public final float level;
        /** How far apart the scene's darker and brighter quarters are: hard sun and shadow make this large. */
        public final float contrast;
        /** Brightness above which a pale pixel counts as white. */
        public final float whiteCut;
        /** True in hard sun with deep shadows, where silver and white look alike to the camera. */
        public final boolean sunny;

        public Light(float level, float contrast) {
            this.level = level;
            this.contrast = contrast;
            this.whiteCut = ColourClassifier.whiteCut(level, contrast);
            this.sunny = contrast >= SUNNY_CONTRAST;
        }
    }

    /** Which version of these colour rules is running, written with survey records. Change it when the rules change. */
    public static final String VERSION = "0.5.11";

    private ColourClassifier() {}

    /** The white cut for a bright, sunny scene. */
    public static final float BRIGHT_WHITE_CUT = 0.80f;
    /** The lowest white cut, for a dull scene. Below this a pale pixel is grey whatever the light. */
    public static final float DULL_WHITE_CUT = 0.55f;
    /** How far above the scene's middle brightness a pale car must be to count as white. */
    static final float WHITE_OVER_SCENE = 1.25f;
    /** The highest white cut, reached only in hard sun. */
    public static final float SUN_WHITE_CUT = 0.90f;
    /** Scene contrast above which part of it lifts the white cut: shadows drag the middle brightness down in sun. */
    static final float CONTRAST_LIFT_FROM = 0.35f;
    /** Scene contrast from which the scene counts as hard sun (overcast field photos measured 0.30-0.32, sunny ones 0.44-0.53). */
    public static final float SUNNY_CONTRAST = 0.40f;
    /** Below this brightness a pale pixel is black (shade on dark grey paint sits just above it). */
    static final float GREY_FLOOR = 0.25f;
    /**
     * Blue sky tints grey and silver cars blue where they face it. Real blue paint is strongly blue
     * somewhere on the car; if even the bluer quarter of a car's blue pixels is weaker than this,
     * the blue is sky tint and those pixels count as pale.
     */
    static final float BLUE_PAINT_SATURATION = 0.70f;
    /** In sun, the other pale colour counts too when it has at least this share of the winner's votes. */
    static final float ALSO_PALE_SHARE = 0.20f;
    /**
     * Close calls count, in any light: a colour with at least this share of the winner's votes is
     * also offered. Byron's rule from the street: "when it's tough to tell, give it to something
     * that's close". On his first 50 Sydney cars this took the game from 38 to 43 of 49 (0.5.11).
     */
    public static final float CLOSE_SHARE = 0.75f;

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

    /**
     * As above, lifted in hard sun. Deep shadows pull a sunny scene's middle brightness down,
     * which would make sunlit silver read white, so strong contrast raises the cut.
     */
    public static float whiteCut(float sceneLight, float contrast) {
        // Start from the ordinary bounded cut and add the lift, so the cut never jumps where the lift begins (RR-022).
        float lift = Math.max(0f, contrast - CONTRAST_LIFT_FROM);
        return Math.min(SUN_WHITE_CUT, Math.max(whiteCut(sceneLight), whiteCut(sceneLight) + lift));
    }

    /** The light in a frame: its middle brightness and the gap between its darker and brighter quarters. */
    public static Light light(int[] image, int width, int height) {
        if (width <= 0 || height <= 0) return new Light(1f, 0f);
        int[] hist = brightnessGrid(image, width, height);
        int n = 0;
        for (int k : hist) n += k;
        return new Light(quantile(hist, n, 0.50f), quantile(hist, n, 0.75f) - quantile(hist, n, 0.25f));
    }

    private static int[] brightnessGrid(int[] image, int width, int height) {
        final int cols = 32, rows = 24;
        int[] hist = new int[256];
        for (int j = 0; j < rows; j++) {
            int y = Math.min(height - 1, (int) ((j + 0.5f) * height / rows));
            for (int i = 0; i < cols; i++) {
                int x = Math.min(width - 1, (int) ((i + 0.5f) * width / cols));
                int p = image[y * width + x];
                int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
                hist[Math.max(r, Math.max(g, b))]++;
            }
        }
        return hist;
    }

    /** The brightness below which the given fraction of the grid falls (the same count rule as sceneLight). */
    private static float quantile(int[] hist, int n, float q) {
        int k = (int) (n * q), seen = 0;
        for (int v = 0; v < 256; v++) {
            seen += hist[v];
            if (seen > k) return v / 255f;
        }
        return 1f;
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
            if (v > GREY_FLOOR) return CarColour.GREY;  // silver and grey are one colour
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

    /** Adds every colour whose votes come within CLOSE_SHARE of the winner's, after the sun alternates. */
    static CarColour[] withClose(CarColour[] also, float[] votes, int best) {
        java.util.List<CarColour> out = new java.util.ArrayList<>(java.util.Arrays.asList(also));
        for (int i = 0; i < votes.length; i++) {
            if (i == best || votes[i] <= 0f || votes[i] < CLOSE_SHARE * votes[best]) continue;
            CarColour c = CarColour.values()[i];
            if (!out.contains(c)) out.add(c);
        }
        return out.size() == also.length ? also : out.toArray(new CarColour[0]);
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
        return classifyBox(image, width, height, box, light(image, width, height));
    }

    /** As above, with the white cut already worked out once for the frame (no sun handling). */
    public static Result classifyBox(int[] image, int width, int height, Box box, float whiteCut) {
        int[] sample = sampleBox(image, width, height, box);
        if (sample == null) return new Result(CarColour.GREY, 0f);
        return classify(sample, sample.length, whiteCut);
    }

    /** As above, with the frame's light worked out once: handles sky tint and hard sun. */
    public static Result classifyBox(int[] image, int width, int height, Box box, Light light) {
        int[] sample = sampleBox(image, width, height, box);
        if (sample == null) return new Result(CarColour.GREY, 0f);
        return classify(sample, sample.length, light);
    }

    /**
     * Classifies a car's body pixels in the given light. Two things go wrong in bright sun:
     * blue sky tints grey and silver paint blue where it faces the sky, and silver in sun is as
     * bright as white in shade. Sky tint is weak blue all over, unlike blue paint, so a car whose
     * blue is all weak has its blue pixels counted as pale. And in hard sun, where brightness
     * can't settle silver against white, a close call between them names the other as well.
     */
    public static Result classify(int[] pixels, int count, Light light) {
        CarColour[] got = new CarColour[count];
        float[] blueSat = new float[count];
        int blues = 0;
        for (int i = 0; i < count; i++) {
            got[i] = classifyPixel(pixels[i], light.whiteCut);
            if (got[i] == CarColour.BLUE) blueSat[blues++] = saturation(pixels[i]);
        }
        boolean skyTint = false;
        if (blues > 0) {
            java.util.Arrays.sort(blueSat, 0, blues);
            // Only in hard sun under a blue sky does tint happen; under cloud blue stays blue (RR-021).
            skyTint = light.sunny && blueSat[Math.min(blues - 1, (int) (blues * 0.75f))] < BLUE_PAINT_SATURATION;
        }
        float[] votes = new float[CarColour.values().length];
        float[] untinted = skyTint ? new float[votes.length] : null;
        float total = 0f;
        for (int i = 0; i < count; i++) {
            CarColour c = got[i];
            if (untinted != null) untinted[c.ordinal()] += weight(c);
            if (skyTint && c == CarColour.BLUE) c = paleByBrightness(pixels[i], light.whiteCut);
            float w = weight(c);
            votes[c.ordinal()] += w;
            total += w;
        }
        int best = 0;
        for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
        CarColour winner = CarColour.values()[best];
        CarColour[] also = NONE;
        if (light.sunny && (winner == CarColour.WHITE || winner == CarColour.GREY)) {
            CarColour other = winner == CarColour.WHITE ? CarColour.GREY : CarColour.WHITE;
            boolean pale = votes[other.ordinal()] >= ALSO_PALE_SHARE * votes[best];
            // If the tint correction is what took this car off Blue, Blue stays possible (RR-021).
            boolean blue = untinted != null && argmax(untinted) == CarColour.BLUE.ordinal();
            if (pale && blue) also = new CarColour[] { other, CarColour.BLUE };
            else if (pale) also = new CarColour[] { other };
            else if (blue) also = new CarColour[] { CarColour.BLUE };
        }
        also = withClose(also, votes, best);
        return new Result(winner, total == 0 ? 0f : votes[best] / total, also);
    }

    private static int argmax(float[] v) {
        int best = 0;
        for (int i = 1; i < v.length; i++) if (v[i] > v[best]) best = i;
        return best;
    }

    static float saturation(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        return max == 0 ? 0f : (max - min) / (float) max;
    }

    static CarColour paleByBrightness(int argb, float whiteCut) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        float v = Math.max(r, Math.max(g, b)) / 255f;
        if (v < 0.20f) return CarColour.BLACK;
        if (v > whiteCut) return CarColour.WHITE;
        if (v > GREY_FLOOR) return CarColour.GREY;
        return CarColour.BLACK;
    }

    /** The body pixels of a box: its middle band, on a grid about 24 by 16. Null if the box is empty. */
    /** The body pixels the classifier reads for a box, or an empty array: for the colour survey. */
    public static int[] bodySample(int[] image, int width, int height, Box box) {
        int[] s = sampleBox(image, width, height, box);
        return s == null ? new int[0] : s;
    }

    static int[] sampleBox(int[] image, int width, int height, Box box) {
        int x0 = clamp((int) ((box.left + box.width() * 0.20f) * width), 0, width - 1);
        int x1 = clamp((int) ((box.right - box.width() * 0.20f) * width), 0, width - 1);
        int y0 = clamp((int) ((box.top + box.height() * 0.35f) * height), 0, height - 1);
        int y1 = clamp((int) ((box.bottom - box.height() * 0.15f) * height), 0, height - 1);
        if (x1 <= x0 || y1 <= y0) return null;
        int stepX = Math.max(1, (x1 - x0) / 24);
        int stepY = Math.max(1, (y1 - y0) / 16);
        int[] sample = new int[((x1 - x0) / stepX + 1) * ((y1 - y0) / stepY + 1)];
        int n = 0;
        for (int y = y0; y <= y1; y += stepY) {
            for (int x = x0; x <= x1; x += stepX) {
                if (n < sample.length) sample[n++] = image[y * width + x];
            }
        }
        return n == sample.length ? sample : java.util.Arrays.copyOf(sample, n);
    }

    private static int clamp(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
