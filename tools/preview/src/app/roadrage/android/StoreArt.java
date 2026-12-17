package app.roadrage.android;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Google Play store art, drawn with the game's own skin: the 512 by 512 app icon and the
 * 1024 by 500 feature graphic. Screenshots come from Preview (see tools/store/make-store-art.sh).
 */
public final class StoreArt {
    public static void main(String[] a) throws Exception {
        File out = new File(a.length > 0 ? a[0] : "build/store");
        out.mkdirs();
        javax.imageio.ImageIO.write(icon(), "png", new File(out, "icon-512.png"));
        javax.imageio.ImageIO.write(feature(), "png", new File(out, "feature-1024x500.png"));
    }

    /** The launcher icon's two layers, full bleed (Play rounds the corners itself), no transparency. */
    static BufferedImage icon() {
        Skin skin = new Skin(IconRender.S / 108f);
        BufferedImage bg = IconRender.background(skin), fg = IconRender.foreground(skin);
        BufferedImage img = new BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        // An adaptive icon shows the middle 72 of its 108 dp; scale that part up to fill 512.
        int crop = Math.round(IconRender.S * 18f / 108f), keep = IconRender.S - 2 * crop;
        g.drawImage(bg, 0, 0, 512, 512, crop, crop, crop + keep, crop + keep, null);
        g.drawImage(fg, 0, 0, 512, 512, crop, crop, crop + keep, crop + keep, null);
        g.dispose();
        return img;
    }

    /** The cartoon street with the title and a few cars, and no buttons or small print. */
    static BufferedImage feature() {
        int w = 1024, h = 500;
        float dp = 1.25f;
        Skin skin = new Skin(dp);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Canvas c = new Canvas(img);
        new Scene(skin).draw(c, w, h, null, 0);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new android.graphics.LinearGradient(0, 0, w * 0.70f, 0,
                new int[]{0xEE0B1626, 0xB30B1626, 0x000B1626}, new float[]{0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fill);
        fill.setShader(null);

        // Cars on the road, the hero car caught with brackets and a star.
        float roadTop = h * 0.355f, roadBot = h * 0.845f, lane = (roadBot - roadTop) / 2f;
        drawCar(skin, c, 600, roadTop + lane * 0.15f, 150, 0xFFE03A3A, Skin.SEDAN, false);
        drawCar(skin, c, 880, roadTop + lane * 0.20f, 120, 0xFFFFFFFF, Skin.SUV, false);
        float hx = 720, hy = roadTop + lane * 1.0f, hw = 190;
        float hh = hw / Skin.aspectOf(Skin.HATCH);
        drawCar(skin, c, hx, hy, hw, 0xFF2EC4F0, Skin.HATCH, false);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(5 * dp);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(Skin.YELLOW);
        IconRender.brackets(c, hx - 14, hy - 14, hx + hw + 14, hy + hh + 14, 5 * dp);
        skin.stickerStar(c, hx + hw * 0.5f, hy + hh * 0.42f, 22 * dp, Skin.YELLOW);
        skin.sticker(c, "+25", hx + hw * 0.5f, hy - 26, 34, Skin.YELLOW, Paint.Align.CENTER, 1f);

        // Title, tilted like the menu's.
        float tx = 48, ty = 56;
        c.save();
        c.rotate(-5f, tx + 190, ty + 110);
        skin.sticker(c, "ROAD", tx, ty + 92, 84, Skin.YELLOW, Paint.Align.LEFT, 1f);
        skin.sticker(c, "RAGE", tx + 58, ty + 196, 84, Skin.PINK, Paint.Align.LEFT, 1f);
        c.restore();
        skin.label(c, "Spot a car. Tap it. It's yours!", tx + 6, ty + 300, 26, Skin.TEXT, Skin.HEAVY, Paint.Align.LEFT);
        for (int i = 0; i < 5; i++) {
            int[] cols = {0xFFE03A3A, 0xFF2E6BE6, 0xFFFFD23F, 0xFF2FB36A, 0xFFFFFFFF};
            skin.carBadge(c, tx + 26 + i * 54, ty + 352, 20, cols[i], 1f);
        }
        return img;
    }

    private static void drawCar(Skin skin, Canvas c, float x, float y, float width, int colour, int kind, boolean left) {
        float hgt = width / Skin.aspectOf(kind);
        skin.car(c, x, y, x + width, y + hgt, colour, kind, left);
    }
}
