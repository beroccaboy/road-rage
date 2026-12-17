package app.roadrage.android;

/**
 * Turns a camera preview frame (NV21) into an upright, smaller ARGB image.
 * The image only lives in memory for one frame and is never saved.
 */
final class FrameConverter {
    int outWidth, outHeight;
    int[] argb = new int[0];

    /** rotation is 0, 90, 180 or 270 degrees clockwise; step is the downscale factor (1 or more). */
    void convert(byte[] nv21, int width, int height, int rotation, int step) {
        boolean swap = rotation == 90 || rotation == 270;
        int ow = (swap ? height : width) / step;
        int oh = (swap ? width : height) / step;
        if (argb.length != ow * oh) argb = new int[ow * oh];
        outWidth = ow;
        outHeight = oh;
        int frameSize = width * height;
        for (int oy = 0; oy < oh; oy++) {
            for (int ox = 0; ox < ow; ox++) {
                int sx, sy;
                switch (rotation) {
                    case 90: sx = oy * step; sy = height - 1 - ox * step; break;
                    case 180: sx = width - 1 - ox * step; sy = height - 1 - oy * step; break;
                    case 270: sx = width - 1 - oy * step; sy = ox * step; break;
                    default: sx = ox * step; sy = oy * step; break;
                }
                if (sx < 0) sx = 0; else if (sx >= width) sx = width - 1;
                if (sy < 0) sy = 0; else if (sy >= height) sy = height - 1;
                int y = (nv21[sy * width + sx] & 0xFF) - 16;
                if (y < 0) y = 0;
                int uvIndex = frameSize + (sy >> 1) * width + (sx & ~1);
                int v = (nv21[uvIndex] & 0xFF) - 128;
                int u = (nv21[uvIndex + 1] & 0xFF) - 128;
                int y1192 = 1192 * y;
                int r = y1192 + 1634 * v;
                int g = y1192 - 833 * v - 400 * u;
                int b = y1192 + 2066 * u;
                r = r < 0 ? 0 : (r > 262143 ? 262143 : r);
                g = g < 0 ? 0 : (g > 262143 ? 262143 : g);
                b = b < 0 ? 0 : (b > 262143 ? 262143 : b);
                argb[oy * ow + ox] = 0xFF000000 | ((r << 6) & 0xFF0000) | ((g >> 2) & 0xFF00) | ((b >> 10) & 0xFF);
            }
        }
    }
}
