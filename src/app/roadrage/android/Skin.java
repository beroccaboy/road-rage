package app.roadrage.android;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * Road Rage's look in one place: colours, type and the drawing pieces every screen shares
 * (panels, chips, sticker text, cartoon cars, stars and confetti). Everything is drawn in code,
 * so there are no image files to licence and it stays sharp on every screen.
 */
final class Skin {
    // Colours.
    static final int INK = 0xFF0B1626;          // deep navy, the base of every panel
    static final int INK_2 = 0xFF15253D;
    static final int PANEL = 0xEE0E1B2E;
    static final int EDGE = 0x26FFFFFF;          // hairline round panels
    static final int YELLOW = 0xFFFFD23F;        // road-sign yellow, the brand colour
    static final int YELLOW_DEEP = 0xFFF5A524;
    static final int PINK = 0xFFFF4F79;
    static final int TEAL = 0xFF2EE6C5;
    static final int GREEN = 0xFF55E07A;
    static final int RED = 0xFFFF5A5A;
    static final int TEXT = 0xFFFFFFFF;
    static final int MUTED = 0xFFA9B7CC;
    static final int GOLD = 0xFFFFC21A;
    static final int[] CONFETTI = {YELLOW, PINK, TEAL, 0xFF6C8CFF, 0xFFFF9A3C, GREEN};

    // Type: Roboto Black for big words, Roboto Medium for labels (both built into Android).
    static final Typeface HEAVY = Typeface.create("sans-serif-black", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    final float dp;
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();

    Skin(float dp) {
        this.dp = dp;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeJoin(Paint.Join.ROUND);
        outline.setStrokeCap(Paint.Cap.ROUND);
    }

    static int alpha(int colour, float a) {
        int base = colour >>> 24;
        int na = Math.max(0, Math.min(255, Math.round(base * a)));
        return (colour & 0x00FFFFFF) | (na << 24);
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, aa = a >>> 24;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255, ba = b >>> 24;
        return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16)
                | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    static int darker(int c, float by) { return mix(c | 0xFF000000, 0xFF000000, by); }
    static int lighter(int c, float by) { return mix(c | 0xFF000000, 0xFFFFFFFF, by); }

    /** Springy 0..1 ease with a little overshoot, for things that pop in. */
    static float pop(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        float s = 1.70158f * 1.4f;
        float u = t - 1f;
        return u * u * ((s + 1f) * u + s) + 1f;
    }

    static float easeOut(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    // ----- Panels and chips -----

    /** A dark rounded panel with a soft shadow and a hairline edge. */
    void panel(Canvas c, float l, float t, float rr, float b, float radius, float alpha) {
        r.set(l, t, rr, b);
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(null);
        fill.setColor(alpha(0x66000000, alpha));
        r.offset(0, 3 * dp);
        c.drawRoundRect(r, radius, radius, fill);
        r.offset(0, -3 * dp);
        fill.setColor(alpha(PANEL, alpha));
        c.drawRoundRect(r, radius, radius, fill);
        stroke.setShader(null);
        stroke.setColor(alpha(EDGE, alpha));
        stroke.setStrokeWidth(1.2f * dp);
        c.drawRoundRect(r, radius, radius, stroke);
    }

    /** A filled pill with a darker lip underneath, like a chunky sticker. */
    void pill(Canvas c, float l, float t, float rr, float b, int colour, float alpha) {
        float radius = (b - t) / 2f;
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(alpha(darker(colour, 0.35f), alpha));
        r.set(l, t + 3 * dp, rr, b + 3 * dp);
        c.drawRoundRect(r, radius, radius, fill);
        fill.setColor(alpha(colour, alpha));
        r.set(l, t, rr, b);
        c.drawRoundRect(r, radius, radius, fill);
        // A gloss along the top.
        fill.setColor(alpha(0x33FFFFFF, alpha));
        r.set(l + radius * 0.5f, t + (b - t) * 0.12f, rr - radius * 0.5f, t + (b - t) * 0.42f);
        c.drawRoundRect(r, radius * 0.4f, radius * 0.4f, fill);
    }

    /**
     * A chunky game button. Pressed buttons sink onto their lip. The label is centred; an optional
     * icon draws to its left (0 none, 1 play triangle, 2 car, 3 back arrow).
     */
    void button(Canvas c, RectF b, String label, float sizeDp, int bg, int fg, boolean pressed, int icon) {
        float lip = 5 * dp, radius = Math.min(b.height() / 2f, 22 * dp);
        float sink = pressed ? lip - 1 * dp : 0f;
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x55000000);
        r.set(b.left, b.top + lip + 3 * dp, b.right, b.bottom + lip + 3 * dp);
        if (!pressed) c.drawRoundRect(r, radius, radius, fill);
        fill.setColor(darker(bg, 0.32f));
        r.set(b.left, b.top + lip, b.right, b.bottom + lip);
        c.drawRoundRect(r, radius, radius, fill);
        fill.setColor(pressed ? darker(bg, 0.06f) : bg);
        r.set(b.left, b.top + sink, b.right, b.bottom + sink);
        c.drawRoundRect(r, radius, radius, fill);
        fill.setColor(0x2EFFFFFF);
        r.set(b.left + radius * 0.4f, b.top + sink + b.height() * 0.1f, b.right - radius * 0.4f, b.top + sink + b.height() * 0.42f);
        c.drawRoundRect(r, radius * 0.5f, radius * 0.5f, fill);
        float tw = measure(label, sizeDp, HEAVY);
        float iconW = icon == 0 ? 0 : sizeDp * dp * (icon == 2 ? 1.9f : 1.0f) + 10 * dp;
        float x0 = (b.left + b.right) / 2f - (tw + iconW) / 2f;
        float cy = (b.top + b.bottom) / 2f + sink;
        if (icon == 1) {
            float s = sizeDp * dp * 0.5f;
            path.reset();
            path.moveTo(x0 + s * 0.2f, cy - s);
            path.lineTo(x0 + s * 1.8f, cy);
            path.lineTo(x0 + s * 0.2f, cy + s);
            path.close();
            stroke.setShader(null);
            stroke.setColor(fg);
            stroke.setStrokeWidth(3 * dp);
            fill.setColor(fg);
            c.drawPath(path, fill);
            c.drawPath(path, stroke);
        } else if (icon == 2) {
            float cw = sizeDp * dp * 1.9f, ch = cw / aspectOf(HATCH);
            car(c, x0, cy - ch / 2f, x0 + cw, cy + ch / 2f, fg == INK ? 0xFF2E6BE6 : 0xFFFFFFFF, HATCH, false);
        } else if (icon == 3) {
            float s = sizeDp * dp * 0.45f;
            stroke.setShader(null);
            stroke.setColor(fg);
            stroke.setStrokeWidth(3.5f * dp);
            c.drawLine(x0 + s * 1.9f, cy, x0, cy, stroke);
            c.drawLine(x0, cy, x0 + s * 0.9f, cy - s * 0.9f, stroke);
            c.drawLine(x0, cy, x0 + s * 0.9f, cy + s * 0.9f, stroke);
        }
        label(c, label, x0 + iconW, cy + sizeDp * dp * 0.36f, sizeDp, fg, HEAVY, Paint.Align.LEFT);
    }

    /** A round medal with a star, bright when earned and grey when not. */
    void medal(Canvas c, float cx, float cy, float radius, boolean earned) {
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        // Ribbon tails.
        int ribbon = earned ? PINK : 0xFF3A4A60;
        path.reset();
        path.moveTo(cx - radius * 0.55f, cy);
        path.lineTo(cx - radius * 0.75f, cy + radius * 1.45f);
        path.lineTo(cx - radius * 0.35f, cy + radius * 1.2f);
        path.lineTo(cx - radius * 0.1f, cy + radius * 1.5f);
        path.lineTo(cx + radius * 0.05f, cy);
        path.close();
        fill.setColor(ribbon);
        c.drawPath(path, fill);
        path.reset();
        path.moveTo(cx + radius * 0.55f, cy);
        path.lineTo(cx + radius * 0.75f, cy + radius * 1.45f);
        path.lineTo(cx + radius * 0.35f, cy + radius * 1.2f);
        path.lineTo(cx + radius * 0.1f, cy + radius * 1.5f);
        path.lineTo(cx - radius * 0.05f, cy);
        path.close();
        fill.setColor(darker(ribbon, 0.15f));
        c.drawPath(path, fill);
        fill.setColor(earned ? YELLOW_DEEP : 0xFF2A3A50);
        c.drawCircle(cx, cy + radius * 0.08f, radius, fill);
        fill.setColor(earned ? YELLOW : 0xFF33445C);
        c.drawCircle(cx, cy, radius, fill);
        fill.setColor(earned ? 0xFFFFE57F : 0xFF3D506A);
        c.drawCircle(cx, cy, radius * 0.74f, fill);
        star(c, cx, cy + radius * 0.04f, radius * 0.52f, earned ? 0xFFFFFFFF : 0xFF5A6E8A);
    }

    // ----- Text -----

    /** Big white text with a dark outline, readable over any camera picture. */
    void sticker(Canvas c, String s, float x, float y, float sizeDp, int colour, Paint.Align align, float alpha) {
        text.setTypeface(HEAVY);
        text.setTextSize(sizeDp * dp);
        text.setTextAlign(align);
        outline.setTypeface(HEAVY);
        outline.setTextSize(sizeDp * dp);
        outline.setTextAlign(align);
        outline.setStrokeWidth(Math.max(3f, sizeDp * 0.16f) * dp);
        outline.setColor(alpha(INK, alpha));
        c.drawText(s, x, y + 1.5f * dp, outline);
        c.drawText(s, x, y, outline);
        text.setColor(alpha(colour, alpha));
        c.drawText(s, x, y, text);
    }

    void label(Canvas c, String s, float x, float y, float sizeDp, int colour, Typeface face, Paint.Align align) {
        text.setTypeface(face);
        text.setTextSize(sizeDp * dp);
        text.setTextAlign(align);
        text.setColor(colour);
        c.drawText(s, x, y, text);
    }

    /** Splits text into lines that fit maxWidth pixels. */
    java.util.List<String> wrap(String s, float maxWidth, float sizeDp, Typeface face) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String trial = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && measure(trial, sizeDp, face) > maxWidth) {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                line.setLength(0);
                line.append(trial);
            }
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }

    float measure(String s, float sizeDp, Typeface face) {
        text.setTypeface(face);
        text.setTextSize(sizeDp * dp);
        return text.measureText(s);
    }

    // ----- Shapes -----

    void star(Canvas c, float cx, float cy, float radius, int colour) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? radius : radius * 0.46f;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(colour);
        c.drawPath(path, fill);
    }

    /** A star with a dark rim, like a sticker. */
    void stickerStar(Canvas c, float cx, float cy, float radius, int colour) {
        star(c, cx, cy + radius * 0.08f, radius * 1.18f, INK);
        star(c, cx, cy, radius, colour);
        star(c, cx - radius * 0.12f, cy - radius * 0.14f, radius * 0.38f, alpha(0x88FFFFFF, 1f));
    }

    /** A four-point sparkle. */
    void sparkle(Canvas c, float cx, float cy, float radius, int colour) {
        path.reset();
        float k = radius * 0.22f;
        path.moveTo(cx, cy - radius);
        path.quadTo(cx + k, cy - k, cx + radius, cy);
        path.quadTo(cx + k, cy + k, cx, cy + radius);
        path.quadTo(cx - k, cy + k, cx - radius, cy);
        path.quadTo(cx - k, cy - k, cx, cy - radius);
        path.close();
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(colour);
        c.drawPath(path, fill);
    }

    /** A tick mark. */
    void tick(Canvas c, float cx, float cy, float size, int colour, float width) {
        stroke.setShader(null);
        stroke.setColor(colour);
        stroke.setStrokeWidth(width);
        path.reset();
        path.moveTo(cx - size * 0.42f, cy + size * 0.02f);
        path.lineTo(cx - size * 0.12f, cy + size * 0.32f);
        path.lineTo(cx + size * 0.45f, cy - size * 0.30f);
        c.drawPath(path, stroke);
    }

    /** A round close button with an X. */
    void closeButton(Canvas c, float cx, float cy, float radius) {
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x55000000);
        c.drawCircle(cx, cy + 2.5f * dp, radius, fill);
        fill.setColor(PANEL);
        c.drawCircle(cx, cy, radius, fill);
        stroke.setColor(EDGE);
        stroke.setStrokeWidth(1.2f * dp);
        c.drawCircle(cx, cy, radius, stroke);
        stroke.setColor(TEXT);
        stroke.setStrokeWidth(3.2f * dp);
        float k = radius * 0.34f;
        c.drawLine(cx - k, cy - k, cx + k, cy + k, stroke);
        c.drawLine(cx + k, cy - k, cx - k, cy + k, stroke);
    }

    // ----- Cars -----

    static final int HATCH = 0, SEDAN = 1, SUV = 2, VAN = 3, BUS = 4;

    /** Length over height for each kind of car, as drawn from the side. */
    static float aspectOf(int kind) {
        switch (kind) {
            case HATCH: return 1.85f;
            case SUV: return 2.0f;
            case VAN: return 2.15f;
            case BUS: return 3.2f;
            default: return 2.35f;
        }
    }

    /**
     * A cheerful cartoon car seen from the side, filling the box (l, t, rr, b), facing right
     * unless flipped. The paint colour is the car's colour; windows, wheels and shine are added.
     */
    void car(Canvas c, float l, float t, float rr, float b, int colour, int kind, boolean faceLeft) {
        float w = rr - l, h = b - t;
        if (w <= 1 || h <= 1) return;
        c.save();
        if (faceLeft) c.scale(-1f, 1f, (l + rr) / 2f, 0f);
        int body = colour | 0xFF000000;
        int shade = darker(body, 0.28f);
        int light = lighter(body, 0.30f);
        int glass = 0xFF233246;
        float wheelR = h * (kind == BUS ? 0.17f : 0.19f);
        float baseY = b - wheelR * 0.95f;           // bottom of the body
        float beltY = t + h * (kind == BUS ? 0.20f : kind == VAN || kind == SUV ? 0.40f : 0.48f);
        float roofY = t + h * (kind == BUS ? 0.02f : 0.04f);

        // Shadow on the road.
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x40000000);
        r.set(l + w * 0.04f, b - h * 0.08f, rr - w * 0.04f, b + h * 0.04f);
        c.drawOval(r, fill);

        // Cabin.
        path.reset();
        if (kind == BUS) {
            r.set(l, roofY, rr, baseY);
            path.addRoundRect(r, h * 0.12f, h * 0.12f, Path.Direction.CW);
        } else {
            float rearX, frontX, roofRear, roofFront;
            switch (kind) {
                case HATCH: rearX = l + w * 0.06f; roofRear = l + w * 0.16f; roofFront = l + w * 0.55f; frontX = l + w * 0.78f; break;
                case SUV: rearX = l + w * 0.04f; roofRear = l + w * 0.08f; roofFront = l + w * 0.62f; frontX = l + w * 0.78f; break;
                case VAN: rearX = l + w * 0.02f; roofRear = l + w * 0.04f; roofFront = l + w * 0.70f; frontX = l + w * 0.86f; break;
                default: rearX = l + w * 0.14f; roofRear = l + w * 0.28f; roofFront = l + w * 0.58f; frontX = l + w * 0.76f; break;
            }
            float cr = h * 0.12f;
            path.moveTo(rearX, beltY + 1);
            path.lineTo(roofRear, roofY + cr);
            path.quadTo(roofRear + cr * 0.4f, roofY, roofRear + cr, roofY);
            path.lineTo(roofFront - cr, roofY);
            path.quadTo(roofFront, roofY, roofFront + cr * 0.6f, roofY + cr * 0.8f);
            path.lineTo(frontX, beltY + 1);
            path.close();
        }
        fill.setColor(body);
        c.drawPath(path, fill);

        // Lower body.
        if (kind != BUS) {
            r.set(l, beltY, rr, baseY);
            fill.setColor(body);
            c.drawRoundRect(r, h * 0.16f, h * 0.16f, fill);
            // Shade along the bottom and shine along the top.
            r.set(l + w * 0.01f, baseY - h * 0.12f, rr - w * 0.01f, baseY);
            fill.setColor(shade);
            c.drawRoundRect(r, h * 0.06f, h * 0.06f, fill);
            r.set(l + w * 0.08f, beltY + h * 0.05f, rr - w * 0.10f, beltY + h * 0.10f);
            fill.setColor(alpha(light, 0.8f));
            c.drawRoundRect(r, h * 0.03f, h * 0.03f, fill);
        } else {
            r.set(l + w * 0.01f, baseY - h * 0.10f, rr - w * 0.01f, baseY);
            fill.setColor(shade);
            c.drawRoundRect(r, h * 0.05f, h * 0.05f, fill);
        }

        // Windows.
        fill.setColor(glass);
        if (kind == BUS) {
            float wy0 = roofY + h * 0.10f, wy1 = roofY + h * 0.40f;
            int n = 5;
            float gap = w * 0.02f, ww = (w * 0.80f - gap * (n - 1)) / n;
            for (int i = 0; i < n; i++) {
                float x0 = l + w * 0.04f + i * (ww + gap);
                r.set(x0, wy0, x0 + ww, wy1);
                c.drawRoundRect(r, h * 0.04f, h * 0.04f, fill);
            }
            r.set(rr - w * 0.12f, wy0, rr - w * 0.02f, baseY - h * 0.22f); // windscreen and door
            c.drawRoundRect(r, h * 0.04f, h * 0.04f, fill);
        } else {
            float inset = h * 0.07f;
            path.reset();
            float rearX, frontX, roofRear, roofFront;
            switch (kind) {
                case HATCH: rearX = l + w * 0.12f; roofRear = l + w * 0.19f; roofFront = l + w * 0.53f; frontX = l + w * 0.71f; break;
                case SUV: rearX = l + w * 0.08f; roofRear = l + w * 0.11f; roofFront = l + w * 0.60f; frontX = l + w * 0.71f; break;
                case VAN: rearX = l + w * 0.48f; roofRear = l + w * 0.48f; roofFront = l + w * 0.68f; frontX = l + w * 0.80f; break;
                default: rearX = l + w * 0.21f; roofRear = l + w * 0.31f; roofFront = l + w * 0.56f; frontX = l + w * 0.69f; break;
            }
            float wy = roofY + inset, by = beltY - h * 0.02f;
            path.moveTo(rearX, by);
            path.lineTo(roofRear, wy);
            path.lineTo(roofFront, wy);
            path.lineTo(frontX, by);
            path.close();
            c.drawPath(path, fill);
            // Pillar between the windows.
            float px = (roofRear + roofFront) / 2f + w * 0.03f;
            if (kind == VAN) {
                r.set(l + w * 0.06f, wy, l + w * 0.40f, by);
                c.drawRoundRect(r, h * 0.04f, h * 0.04f, fill);
            }
            stroke.setShader(null);
            stroke.setColor(body);
            stroke.setStrokeWidth(Math.max(1.5f, w * 0.025f));
            c.drawLine(px, wy - 1, px - w * 0.01f, by + 1, stroke);
            // Glint on the glass.
            stroke.setColor(0x55FFFFFF);
            stroke.setStrokeWidth(Math.max(1f, h * 0.035f));
            c.drawLine(roofFront - w * 0.06f, wy + h * 0.04f, roofFront - w * 0.12f, by - h * 0.04f, stroke);
        }

        // Lights.
        fill.setColor(0xFFFFF3B0);
        r.set(rr - w * 0.035f, beltY + h * 0.08f, rr - w * 0.002f, beltY + h * 0.17f);
        c.drawRoundRect(r, h * 0.03f, h * 0.03f, fill);
        fill.setColor(0xFFFF4B4B);
        r.set(l + w * 0.002f, beltY + h * 0.06f, l + w * 0.03f, beltY + h * 0.15f);
        c.drawRoundRect(r, h * 0.03f, h * 0.03f, fill);

        // Wheels.
        float[] wx = kind == BUS ? new float[]{l + w * 0.16f, rr - w * 0.20f}
                : kind == HATCH ? new float[]{l + w * 0.22f, rr - w * 0.21f}
                : new float[]{l + w * 0.20f, rr - w * 0.20f};
        for (float x : wx) {
            fill.setColor(0xFF15171C);
            c.drawCircle(x, b - wheelR, wheelR, fill);
            fill.setColor(0xFFB9C0CB);
            c.drawCircle(x, b - wheelR, wheelR * 0.48f, fill);
            fill.setColor(0xFF6B7380);
            c.drawCircle(x, b - wheelR, wheelR * 0.18f, fill);
        }
        c.restore();
    }

    /** A car badge for the HUD: the car on a soft round plate. */
    void carBadge(Canvas c, float cx, float cy, float radius, int colour, float alpha) {
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new RadialGradient(cx, cy - radius * 0.3f, radius * 1.2f,
                alpha(0xFFFFFFFF, alpha), alpha(0xFFDDE6F2, alpha), Shader.TileMode.CLAMP));
        fill.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, radius, fill);
        fill.setShader(null);
        stroke.setColor(alpha(colour | 0xFF000000, alpha));
        stroke.setStrokeWidth(3.5f * dp);
        c.drawCircle(cx, cy, radius - 1.75f * dp, stroke);
        float cw = radius * 1.55f, ch = cw / aspectOf(HATCH);
        car(c, cx - cw / 2f, cy - ch / 2f + radius * 0.08f, cx + cw / 2f, cy + ch / 2f + radius * 0.08f, colour, HATCH, false);
    }

    // ----- Effects -----

    /** One piece of confetti: a small spinning ribbon. */
    void confetti(Canvas c, float x, float y, float size, float angleDeg, int colour, float alpha) {
        c.save();
        c.rotate(angleDeg, x, y);
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(alpha(colour, alpha));
        float squash = (float) Math.abs(Math.cos(Math.toRadians(angleDeg * 2.3f)));
        r.set(x - size * 0.5f, y - size * 0.22f * (0.35f + 0.65f * squash), x + size * 0.5f, y + size * 0.22f * (0.35f + 0.65f * squash));
        c.drawRoundRect(r, size * 0.08f, size * 0.08f, fill);
        c.restore();
    }

    /** A soft glow behind something. */
    void glow(Canvas c, float cx, float cy, float radius, int colour, float alpha) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new RadialGradient(cx, cy, Math.max(1f, radius),
                new int[]{alpha(colour, 0.55f * alpha), alpha(colour, 0.18f * alpha), alpha(colour, 0f)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius, fill);
        fill.setShader(null);
    }

    /** Fills a rect with a top-to-bottom gradient. */
    void gradient(Canvas c, float l, float t, float rr, float b, int top, int bottom) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF); // a shader is drawn at the paint's alpha, so make it opaque
        fill.setShader(new LinearGradient(0, t, 0, b, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(l, t, rr, b, fill);
        fill.setShader(null);
    }
}
