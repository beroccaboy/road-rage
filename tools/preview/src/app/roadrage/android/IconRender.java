package app.roadrage.android;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Draws the app icon layers with the game's own Skin, at 432 by 432 (108 dp at xxxhdpi).
 * tools/icons/make_icons.py scales them into res/. Not part of the app.
 */
public final class IconRender {
    // 432 for the launcher icon; StoreArt draws at 768 so the visible 72 of 108 dp is exactly 512 pixels.
    static int S = Integer.getInteger("icon.size", 432);

    public static void main(String[] a) throws Exception {
        File out = new File(a.length > 0 ? a[0] : "build/icons");
        out.mkdirs();
        Skin skin = new Skin(S / 108f);
        write(background(skin), new File(out, "background.png"));
        write(foreground(skin), new File(out, "foreground.png"));
    }

    static void write(BufferedImage img, File f) throws Exception { javax.imageio.ImageIO.write(img, "png", f); }

    static BufferedImage background(Skin skin) {
        BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Canvas c = new Canvas(img);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setShader(new android.graphics.RadialGradient(S * 0.5f, S * 0.36f, S * 0.75f, 0xFFFFE27A, 0xFFFFB21E, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, S, S, p);
        p.setShader(null);
        // A road across the lower part.
        float top = S * 0.60f, bottom = S * 0.86f;
        p.setColor(0xFF3D424B);
        c.drawRect(0, top, S, bottom, p);
        p.setColor(0xFFFFFFFF);
        c.drawRect(0, top - S * 0.018f, S, top, p);
        c.drawRect(0, bottom, S, bottom + S * 0.018f, p);
        float dash = S * 0.09f;
        for (float x = -dash * 0.3f; x < S; x += dash * 2) c.drawRect(x, (top + bottom) / 2 - S * 0.01f, x + dash, (top + bottom) / 2 + S * 0.01f, p);
        return img;
    }

    static BufferedImage foreground(Skin skin) {
        BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Canvas c = new Canvas(img);
        // The safe zone is the middle 66 dp circle (264 px); keep the art inside it.
        float cw = S * 0.50f, ch = cw / Skin.aspectOf(Skin.HATCH);
        float cx = S * 0.5f, carBottom = S * 0.715f;
        float l = cx - cw / 2f, t = carBottom - ch;
        skin.car(c, l, t, l + cw, carBottom, 0xFFFF4F79, Skin.HATCH, false);
        // Catch brackets round the car.
        float pad = S * 0.045f;
        brackets(c, l - pad, t - pad, l + cw + pad, carBottom + pad * 0.6f, S * 0.028f);
        // Sparkles.
        skin.sparkle(c, S * 0.70f, S * 0.30f, S * 0.07f, 0xFFFFFFFF);
        skin.sparkle(c, S * 0.31f, S * 0.33f, S * 0.04f, 0xFFFFFFFF);
        return img;
    }

    static void brackets(Canvas c, float l, float t, float r, float b, float width) {
        float k = Math.min(r - l, b - t) * 0.30f;
        Path path = new Path();
        path.moveTo(l, t + k); path.lineTo(l, t); path.lineTo(l + k, t);
        path.moveTo(r - k, t); path.lineTo(r, t); path.lineTo(r, t + k);
        path.moveTo(r, b - k); path.lineTo(r, b); path.lineTo(r - k, b);
        path.moveTo(l + k, b); path.lineTo(l, b); path.lineTo(l, b - k);
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeCap(Paint.Cap.ROUND);
        s.setStrokeJoin(Paint.Join.ROUND);
        s.setColor(Skin.INK);
        s.setStrokeWidth(width * 1.9f);
        c.drawPath(path, s);
        s.setColor(0xFFFFFFFF);
        s.setStrokeWidth(width);
        c.drawPath(path, s);
    }
}
