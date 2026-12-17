package app.roadrage.android;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** The cartoon street used for pretend traffic and behind the menus. */
final class Scene {
    private final Skin skin;
    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    Scene(Skin skin) {
        this.skin = skin;
        this.dp = skin.dp;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Draws the street filling w by h, with the demo's cars if there are any. */
    void draw(Canvas c, int w, int h, DemoTraffic demo, long now) {
        if (h > 0 && demo != null) demo.screenAspect = w / (float) h;
        float horizon = h * 0.30f, kerbTop = h * 0.335f, roadTop = h * 0.355f, roadBot = h * 0.845f;
        // Sky with a soft sun.
        skin.gradient(c, 0, 0, w, horizon, 0xFF5BB8F5, 0xFFBDE6FF);
        skin.glow(c, w * 0.78f, h * 0.10f, h * 0.22f, 0xFFFFF6C8, 1f);
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFF4C2);
        c.drawCircle(w * 0.78f, h * 0.10f, h * 0.055f, fill);
        // Fluffy clouds drifting slowly.
        float drift = (now / 60f) % (w + 400 * dp);
        cloud(c, w * 0.18f + drift * 0.3f % (w * 0.9f), h * 0.08f, 34 * dp);
        cloud(c, (w * 0.55f + drift * 0.18f) % (w + 200 * dp) - 100 * dp, h * 0.15f, 26 * dp);
        // Two rows of rolling hills.
        hills(c, w, horizon, h * 0.10f, 0xFF7FCB76, 0.0035f, 1.3f);
        hills(c, w, horizon, h * 0.055f, 0xFF5DB25C, 0.0062f, 4.1f);
        // Trees along the far footpath.
        for (int i = 0; i < 9; i++) {
            float tx = (i + 0.35f) * w / 9f + (i % 2) * 18 * dp;
            float tr = h * (0.028f + 0.008f * (i % 3));
            fill.setColor(0xFF7A5232);
            c.drawRect(tx - tr * 0.16f, horizon - tr * 0.3f, tx + tr * 0.16f, kerbTop, fill);
            fill.setColor(i % 2 == 0 ? 0xFF3E9A4C : 0xFF49A957);
            c.drawCircle(tx, horizon - tr * 0.9f, tr, fill);
            c.drawCircle(tx - tr * 0.6f, horizon - tr * 0.5f, tr * 0.7f, fill);
            c.drawCircle(tx + tr * 0.6f, horizon - tr * 0.5f, tr * 0.7f, fill);
        }
        // Footpath and kerb.
        fill.setColor(0xFFD9D4C7);
        c.drawRect(0, horizon, w, kerbTop, fill);
        fill.setColor(0xFFB9B3A5);
        c.drawRect(0, kerbTop, w, roadTop, fill);
        // Road.
        skin.gradient(c, 0, roadTop, w, roadBot, 0xFF4F5560, 0xFF3D424B);
        stroke.setShader(null);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(0xEEFFFFFF);
        float dash = 46 * dp, phase = (now / 5f) % (dash * 2);
        stroke.setStrokeWidth(4 * dp);
        for (float y : new float[]{0.478f, 0.622f}) {
            for (float x = -phase; x < w + dash; x += dash * 2) c.drawLine(x, h * y, x + dash * 0.9f, h * y, stroke);
        }
        stroke.setColor(0xFFFFD23F);
        stroke.setStrokeWidth(3 * dp);
        c.drawLine(0, roadTop + 4 * dp, w, roadTop + 4 * dp, stroke);
        // Near kerb with red and white stripes, then grass.
        fill.setColor(0xFFE9E9E9);
        c.drawRect(0, roadBot, w, roadBot + 10 * dp, fill);
        fill.setColor(0xFFE2504C);
        float stripe = 26 * dp;
        for (float x = -((now / 5f) % (stripe * 2)); x < w; x += stripe * 2) c.drawRect(x, roadBot, x + stripe, roadBot + 10 * dp, fill);
        skin.gradient(c, 0, roadBot + 10 * dp, w, h, 0xFF6CC25F, 0xFF4E9F48);
        // Cars, far lane first so nearer cars sit in front.
        for (int lane = 0; lane < DemoTraffic.LANES.length; lane++) {
            if (demo == null) break;
            for (DemoTraffic.Car car : demo.cars) {
                if ((int) car.lane != lane) continue;
                app.roadrage.core.Box b = DemoTraffic.boxOf(car);
                float bob = (float) Math.sin(now / 90.0 + car.hashCode() % 7) * 0.6f * dp;
                skin.car(c, b.left * w, b.top * h + bob, b.right * w, b.bottom * h + bob,
                        car.colour.argb, car.kind, car.speed < 0);
            }
        }
    }

    private void cloud(Canvas c, float x, float y, float r) {
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xEEFFFFFF);
        c.drawCircle(x, y, r, fill);
        c.drawCircle(x + r * 0.9f, y + r * 0.2f, r * 0.75f, fill);
        c.drawCircle(x - r * 0.9f, y + r * 0.25f, r * 0.65f, fill);
        rect.set(x - r * 1.5f, y, x + r * 1.6f, y + r * 0.8f);
        c.drawRoundRect(rect, r * 0.4f, r * 0.4f, fill);
    }

    private void hills(Canvas c, int w, float base, float height, int colour, float freq, float seed) {
        path.reset();
        path.moveTo(0, base);
        for (float x = 0; x <= w + 20; x += 20) {
            float y = base - height * (0.55f + 0.45f * (float) Math.sin(x / dp * freq * 6 + seed));
            path.lineTo(x, y);
        }
        path.lineTo(w, base);
        path.close();
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(colour);
        c.drawPath(path, fill);
    }
}
