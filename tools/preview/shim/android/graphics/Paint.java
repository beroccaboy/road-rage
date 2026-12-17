package android.graphics;
import java.awt.*;
import java.awt.font.*;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FAKE_BOLD_TEXT_FLAG = 32;
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Cap { BUTT, ROUND, SQUARE }
    public enum Join { MITER, ROUND, BEVEL }
    public enum Align { LEFT, CENTER, RIGHT }
    int color = 0xFF000000; Style style = Style.FILL; float strokeWidth = 0; Cap cap = Cap.BUTT; Join join = Join.MITER;
    float textSize = 12; Align align = Align.LEFT; Typeface typeface = Typeface.DEFAULT; boolean fakeBold;
    float shadowR, shadowDx, shadowDy; int shadowColor; Shader shader; float letterSpacing;
    public Paint() {}
    public Paint(int flags) { fakeBold = (flags & FAKE_BOLD_TEXT_FLAG) != 0; }
    public Paint(Paint o) { color = o.color; style = o.style; strokeWidth = o.strokeWidth; cap = o.cap; join = o.join; textSize = o.textSize; align = o.align; typeface = o.typeface; fakeBold = o.fakeBold; shadowR = o.shadowR; shadowDx = o.shadowDx; shadowDy = o.shadowDy; shadowColor = o.shadowColor; shader = o.shader; letterSpacing = o.letterSpacing; }
    public void setColor(int c) { color = c; }
    public int getColor() { return color; }
    public void setAlpha(int a) { color = (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }
    public int getAlpha() { return color >>> 24; }
    public void setStyle(Style s) { style = s; }
    public Style getStyle() { return style; }
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public float getStrokeWidth() { return strokeWidth; }
    public void setStrokeCap(Cap c) { cap = c; }
    public void setStrokeJoin(Join j) { join = j; }
    public void setTextSize(float s) { textSize = s; }
    public float getTextSize() { return textSize; }
    public void setTextAlign(Align a) { align = a; }
    public void setTypeface(Typeface t) { typeface = t; }
    public Typeface getTypeface() { return typeface; }
    public void setFakeBoldText(boolean b) { fakeBold = b; }
    public void setLetterSpacing(float s) { letterSpacing = s; }
    public void setShadowLayer(float r, float dx, float dy, int c) { shadowR = r; shadowDx = dx; shadowDy = dy; shadowColor = c; }
    public void clearShadowLayer() { shadowR = 0; }
    public Shader setShader(Shader s) { shader = s; return s; }
    public void setAntiAlias(boolean b) {}
    Font font() {
        boolean heavy = typeface.style == Typeface.BOLD || typeface.style == Typeface.BOLD_ITALIC || fakeBold
                || typeface.family.contains("black") || typeface.family.contains("medium");
        Font f = new Font(heavy ? "DejaVu Sans" : "DejaVu Sans", heavy ? Font.BOLD : Font.PLAIN, 1).deriveFont(textSize * 0.92f);
        if (letterSpacing != 0) {
            java.util.Map<TextAttribute, Object> m = new java.util.HashMap<>();
            m.put(TextAttribute.TRACKING, letterSpacing);
            f = f.deriveFont(m);
        }
        return f;
    }
    static final Graphics2D MEASURE = new java.awt.image.BufferedImage(1, 1, 2).createGraphics();
    public float measureText(String s) { return (float) font().getStringBounds(s, MEASURE.getFontRenderContext()).getWidth(); }
    public float descent() { return MEASURE.getFontMetrics(font()).getDescent(); }
    public float ascent() { return -MEASURE.getFontMetrics(font()).getAscent(); }
}
