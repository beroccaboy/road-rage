package android.graphics;
public class LinearGradient extends Shader {
    public LinearGradient(float x0, float y0, float x1, float y1, int c0, int c1, TileMode t) {
        awt = new java.awt.GradientPaint(x0, y0, new java.awt.Color(c0, true), x1, y1, new java.awt.Color(c1, true));
    }
    public LinearGradient(float x0, float y0, float x1, float y1, int[] cs, float[] pos, TileMode t) {
        java.awt.Color[] c = new java.awt.Color[cs.length];
        float[] p = pos;
        if (p == null) { p = new float[cs.length]; for (int i = 0; i < cs.length; i++) p[i] = i / (float) (cs.length - 1); }
        for (int i = 0; i < cs.length; i++) c[i] = new java.awt.Color(cs[i], true);
        if (x0 == x1 && y0 == y1) y1 += 0.01f;
        awt = new java.awt.LinearGradientPaint(x0, y0, x1, y1, p, c);
    }
}
