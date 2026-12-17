package android.graphics;
public class RadialGradient extends Shader {
    public RadialGradient(float x, float y, float r, int c0, int c1, TileMode t) {
        this(x, y, r, new int[]{c0, c1}, null, t);
    }
    public RadialGradient(float x, float y, float r, int[] cs, float[] pos, TileMode t) {
        java.awt.Color[] c = new java.awt.Color[cs.length];
        float[] p = pos;
        if (p == null) { p = new float[cs.length]; for (int i = 0; i < cs.length; i++) p[i] = i / (float) (cs.length - 1); }
        for (int i = 0; i < cs.length; i++) c[i] = new java.awt.Color(cs[i], true);
        awt = new java.awt.RadialGradientPaint(x, y, Math.max(0.1f, r), p, c);
    }
}
