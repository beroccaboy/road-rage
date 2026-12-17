package android.graphics;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
public class Canvas {
    final Graphics2D g; final int w, h;
    private final ArrayDeque<AffineTransform> stack = new ArrayDeque<>();
    public Canvas(BufferedImage img) {
        g = img.createGraphics(); w = img.getWidth(); h = img.getHeight();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public int save() { stack.push(g.getTransform()); return stack.size(); }
    public void restore() { if (!stack.isEmpty()) g.setTransform(stack.pop()); }
    public void translate(float dx, float dy) { g.translate(dx, dy); }
    public void scale(float sx, float sy) { g.scale(sx, sy); }
    public void scale(float sx, float sy, float px, float py) { g.translate(px, py); g.scale(sx, sy); g.translate(-px, -py); }
    public void rotate(float deg) { g.rotate(Math.toRadians(deg)); }
    public void rotate(float deg, float px, float py) { g.rotate(Math.toRadians(deg), px, py); }
    public void drawColor(int c) { g.setPaint(new java.awt.Color(c, true)); g.fill(new Rectangle(0, 0, w, h)); }
    private void paintShape(Shape s, Paint p) {
        if (p.shadowR > 0 && Color.alpha(p.shadowColor) > 0) {
            // A soft shadow: a few blurred-looking copies.
            AffineTransform t = g.getTransform();
            int base = p.shadowColor;
            for (int i = 3; i >= 1; i--) {
                float grow = p.shadowR * i / 3f;
                int a = (int) (Color.alpha(base) * 0.18f);
                g.setPaint(new java.awt.Color((base & 0xFFFFFF) | (a << 24), true));
                g.translate(p.shadowDx, p.shadowDy);
                if (p.style == Paint.Style.STROKE) g.setStroke(stroke(p, p.strokeWidth + grow));
                Shape grown = new BasicStroke(grow, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(s);
                g.fill(grown); g.fill(s);
                g.setTransform(t);
            }
        }
        g.setPaint(p.shader != null ? p.shader.awt : new java.awt.Color(p.color, true));
        if (p.shader != null && Color.alpha(p.color) < 255) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Color.alpha(p.color) / 255f));
        if (p.style == Paint.Style.STROKE) { g.setStroke(stroke(p, p.strokeWidth)); g.draw(s); }
        else { g.fill(s); if (p.style == Paint.Style.FILL_AND_STROKE) { g.setStroke(stroke(p, p.strokeWidth)); g.draw(s); } }
        g.setComposite(AlphaComposite.SrcOver);
    }
    private static Stroke stroke(Paint p, float w) {
        int cap = p.cap == Paint.Cap.ROUND ? BasicStroke.CAP_ROUND : p.cap == Paint.Cap.SQUARE ? BasicStroke.CAP_SQUARE : BasicStroke.CAP_BUTT;
        int join = p.join == Paint.Join.ROUND ? BasicStroke.JOIN_ROUND : p.join == Paint.Join.BEVEL ? BasicStroke.JOIN_BEVEL : BasicStroke.JOIN_MITER;
        return new BasicStroke(Math.max(w, 1f), cap, join);
    }
    public void drawRect(float l, float t, float r, float b, Paint p) { paintShape(new Rectangle2D.Float(l, t, r - l, b - t), p); }
    public void drawRect(RectF r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) { paintShape(new RoundRectangle2D.Float(r.left, r.top, r.width(), r.height(), 2 * rx, 2 * ry), p); }
    public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint p) { drawRoundRect(new RectF(l, t, r, b), rx, ry, p); }
    public void drawCircle(float x, float y, float r, Paint p) { paintShape(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), p); }
    public void drawOval(RectF r, Paint p) { paintShape(new Ellipse2D.Float(r.left, r.top, r.width(), r.height()), p); }
    public void drawArc(RectF r, float start, float sweep, boolean useCenter, Paint p) {
        paintShape(new Arc2D.Float(r.left, r.top, r.width(), r.height(), -start, -sweep, useCenter ? Arc2D.PIE : Arc2D.OPEN), p);
    }
    public void drawLine(float x0, float y0, float x1, float y1, Paint p) {
        Paint q = new Paint(p); q.style = Paint.Style.STROKE; paintShape(new Line2D.Float(x0, y0, x1, y1), q);
    }
    public void drawPath(Path path, Paint p) { paintShape(path.p, p); }
    public void drawText(String s, float x, float y, Paint p) {
        if (s.isEmpty()) return;
        Font f = p.font();
        java.awt.font.GlyphVector gv = f.createGlyphVector(g.getFontRenderContext(), s);
        float tw = (float) f.getStringBounds(s, g.getFontRenderContext()).getWidth();
        float dx = p.align == Paint.Align.CENTER ? -tw / 2f : p.align == Paint.Align.RIGHT ? -tw : 0;
        Shape outline = gv.getOutline(x + dx, y);
        Paint q = new Paint(p);
        if (q.style == Paint.Style.FILL) q.style = Paint.Style.FILL;
        paintShape(outline, q);
    }
}
