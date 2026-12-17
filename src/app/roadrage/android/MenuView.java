package app.roadrage.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

/** The start screen, drawn over the cartoon street with pretend traffic going by. */
final class MenuView extends View {
    interface Listener {
        void onPlay();
        void onDemo();
        void onGarage();
        void onSoundToggled();
    }

    static final int PLAY = 0, DEMO = 1, GARAGE = 2, SOUND = 3;

    private final float dp;
    private final Skin skin;
    private final Scene scene;
    private final DemoTraffic traffic = new DemoTraffic();
    private final Buttons buttons = new Buttons(4);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private Listener listener;
    private int bestScore, carsCaught;
    private boolean soundOn = true;
    private boolean running;
    private long shownAt = -1;
    private int insetL, insetT, insetR, insetB;
    private final boolean calm; // phone's "Remove animations" is on: the street stands still (RR-012)
    private final A11y a11y;

    MenuView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        skin = new Skin(dp);
        scene = new Scene(skin);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        calm = Ui.reducedMotion(context);
        a11y = new A11y(this);
        // Fill the road before the menu shows, so cars are already driving by.
        long t = SystemClock.uptimeMillis() - 12_000;
        for (int i = 0; i < 180; i++) traffic.step(t + i * 66L);
    }

    void setListener(Listener l) { listener = l; }

    void setStats(int bestScore, int carsCaught, boolean soundOn) {
        this.bestScore = bestScore;
        this.carsCaught = carsCaught;
        this.soundOn = soundOn;
        invalidate();
    }

    void start() { running = true; postInvalidateOnAnimation(); }

    void stop() { running = false; }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
        int[] s = Ui.safeInsets(in);
        insetL = s[0]; insetT = s[1]; insetR = s[2]; insetB = s[3];
        return super.onApplyWindowInsets(in);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int clicked = buttons.onTouch(e);
        invalidate();
        if (clicked < 0 || listener == null) return true;
        performClick();
        switch (clicked) {
            case PLAY: listener.onPlay(); break;
            case DEMO: listener.onDemo(); break;
            case GARAGE: listener.onGarage(); break;
            case SOUND: listener.onSoundToggled(); break;
            default: break;
        }
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override public boolean dispatchHoverEvent(MotionEvent e) {
        return a11y.onHover(e) || super.dispatchHoverEvent(e);
    }

    private Runnable act(final int which) {
        return new Runnable() {
            @Override public void run() {
                if (listener == null) return;
                switch (which) {
                    case PLAY: listener.onPlay(); break;
                    case DEMO: listener.onDemo(); break;
                    case GARAGE: listener.onGarage(); break;
                    case SOUND: listener.onSoundToggled(); break;
                    default: break;
                }
            }
        };
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        if (shownAt < 0) shownAt = now;
        float age = calm ? 10f : (now - shownAt) / 1000f;
        int w = getWidth(), h = getHeight();
        if (!calm) traffic.step(now);
        scene.draw(c, w, h, traffic, now);
        // A dark wash on the left so the title and words stand out.
        fill.setShader(new android.graphics.LinearGradient(0, 0, w * 0.75f, 0,
                new int[]{0xF20B1626, 0xCC0B1626, 0x000B1626}, new float[]{0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
        c.drawRect(0, 0, w, h, fill);
        fill.setShader(null);

        // Lay out on an 800 by 380 dp board, shrunk to fit smaller screens.
        float bw = 800 * dp, bh = 380 * dp;
        float availW = w - insetL - insetR, availH = h - insetT - insetB;
        float k = Math.min(1f, Math.min(availW / bw, availH / bh));
        float ox = insetL + (availW - bw * k) / 2f, oy = insetT + (availH - bh * k) / 2f;
        c.save();
        c.translate(ox, oy);
        c.scale(k, k);

        // Title.
        float in = Skin.pop(Math.min(1f, age / 0.6f));
        float tx = 24 * dp, ty = 40 * dp;
        c.save();
        c.rotate(-5f, tx + 150 * dp, ty + 90 * dp);
        c.scale(in, in, tx + 150 * dp, ty + 90 * dp);
        skin.sticker(c, "ROAD", tx, ty + 76 * dp, 84, Skin.YELLOW, Paint.Align.LEFT, 1f);
        skin.sticker(c, "RAGE", tx + 46 * dp, ty + 158 * dp, 84, Skin.PINK, Paint.Align.LEFT, 1f);
        // A little car racing along beside the first word.
        float carX = tx + skin.measure("ROAD", 84, Skin.HEAVY) + 30 * dp + (calm ? 0f : (float) Math.sin(age * 2.2) * 6 * dp);
        float cw = 96 * dp, ch = cw / Skin.aspectOf(Skin.HATCH), carTop = ty + 22 * dp;
        for (int i = 0; i < 3; i++) {
            stroke.setColor(Skin.alpha(0xFFFFFFFF, 0.85f - i * 0.2f));
            stroke.setStrokeWidth(4 * dp);
            float ly = carTop + ch * 0.35f + i * 12 * dp;
            c.drawLine(carX - (34 + i * 12) * dp, ly, carX - 8 * dp, ly, stroke);
        }
        skin.car(c, carX, carTop, carX + cw, carTop + ch, 0xFF2EC4F0, Skin.HATCH, false);
        c.restore();

        skin.label(c, "Catch cars by colour!", tx + 4 * dp, ty + 222 * dp, 24, Skin.TEXT, Skin.HEAVY, Paint.Align.LEFT);
        String stats = bestScore > 0 ? "Best score " + bestScore + "   \u00B7   " + carsCaught + " cars in your garage"
                : carsCaught > 0 ? carsCaught + " cars in your garage" : "Spot a car, tap it, it's yours";
        skin.stickerStar(c, tx + 14 * dp, ty + 252 * dp, 11 * dp, Skin.YELLOW);
        skin.label(c, stats, tx + 34 * dp, ty + 258 * dp, 15, Skin.MUTED, Skin.MEDIUM, Paint.Align.LEFT);
        // Privacy, at the bottom, on its own solid backing so it reads over the traffic (RR-013).
        String p1 = "Camera pictures stay on this phone and aren't saved. Number plates are never read.";
        String p2 = "Your scores, garage and settings are kept on this phone.";
        float pwid = Math.max(skin.measure(p1, 12, Skin.MEDIUM), skin.measure(p2, 12, Skin.MEDIUM)) + 28 * dp;
        RectF priv = new RectF(tx - 6 * dp, bh - 50 * dp, tx - 6 * dp + pwid, bh - 4 * dp);
        skin.panel(c, priv.left, priv.top, priv.right, priv.bottom, 14 * dp, 1f);
        skin.label(c, p1, priv.left + 14 * dp, priv.top + 20 * dp, 12, 0xFFC3CEDE, Skin.MEDIUM, Paint.Align.LEFT);
        skin.label(c, p2, priv.left + 14 * dp, priv.top + 37 * dp, 12, 0xFFC3CEDE, Skin.MEDIUM, Paint.Align.LEFT);

        // Buttons on the right.
        float bx = bw - 330 * dp, by = 92 * dp;
        RectF play = new RectF(bx, by, bx + 300 * dp, by + 72 * dp);
        RectF demo = new RectF(bx, by + 96 * dp, bx + 300 * dp, by + 152 * dp);
        RectF garage = new RectF(bx, by + 176 * dp, bx + 300 * dp, by + 232 * dp);
        float bob = calm ? 1f : 1f + 0.03f * (float) Math.sin(age * 4.0);
        c.save();
        c.scale(bob, bob, play.centerX(), play.centerY());
        skin.button(c, play, "PLAY!", 30, Skin.YELLOW, Skin.INK, buttons.isPressed(PLAY), 1);
        c.restore();
        skin.button(c, demo, "PRETEND TRAFFIC", 18, Skin.TEAL, Skin.INK, buttons.isPressed(DEMO), 2);
        skin.button(c, garage, "MY GARAGE", 18, 0xFF2A3B55, Skin.TEXT, buttons.isPressed(GARAGE), 2);
        // Sound switch, top right of the board.
        float sx = bw - 46 * dp, sy = 32 * dp, sr = 24 * dp;
        RectF sound = new RectF(sx - sr, sy - sr, sx + sr, sy + sr);
        soundButton(c, sx, sy, sr, soundOn, buttons.isPressed(SOUND));
        c.restore();

        float slop = 6 * dp;
        buttons.place(PLAY, map(play, ox, oy, k), slop);
        buttons.place(DEMO, map(demo, ox, oy, k), slop);
        buttons.place(GARAGE, map(garage, ox, oy, k), slop);
        buttons.place(SOUND, map(sound, ox, oy, k), 12 * dp);

        a11y.begin();
        a11y.add(10, map(new RectF(tx, ty, bx - 20 * dp, ty + 270 * dp), ox, oy, k), "Road Rage. Catch cars by colour! " + stats, null);
        a11y.add(PLAY, map(play, ox, oy, k), "Play with the camera", act(PLAY));
        a11y.add(DEMO, map(demo, ox, oy, k), "Pretend traffic, play without the camera", act(DEMO));
        a11y.add(GARAGE, map(garage, ox, oy, k), "My garage", act(GARAGE));
        a11y.add(SOUND, map(sound, ox, oy, k), soundOn ? "Sound is on. Turn sound off" : "Sound is off. Turn sound on", act(SOUND));
        a11y.add(11, map(priv, ox, oy, k), p1 + " " + p2, null);
        a11y.end();
        if (running && !calm) postInvalidateOnAnimation();
    }

    private RectF map(RectF r, float ox, float oy, float k) {
        return new RectF(ox + r.left * k, oy + r.top * k, ox + r.right * k, oy + r.bottom * k);
    }

    private void soundButton(Canvas c, float cx, float cy, float r, boolean on, boolean pressed) {
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x55000000);
        c.drawCircle(cx, cy + 3 * dp, r, fill);
        fill.setColor(pressed ? Skin.INK_2 : Skin.PANEL);
        c.drawCircle(cx, cy, r, fill);
        stroke.setColor(Skin.EDGE);
        stroke.setStrokeWidth(1.2f * dp);
        c.drawCircle(cx, cy, r, stroke);
        // Speaker.
        android.graphics.Path p = new android.graphics.Path();
        float s = r * 0.42f, x0 = cx - r * 0.45f;
        p.moveTo(x0, cy - s * 0.45f);
        p.lineTo(x0 + s * 0.5f, cy - s * 0.45f);
        p.lineTo(x0 + s * 1.15f, cy - s);
        p.lineTo(x0 + s * 1.15f, cy + s);
        p.lineTo(x0 + s * 0.5f, cy + s * 0.45f);
        p.lineTo(x0, cy + s * 0.45f);
        p.close();
        fill.setColor(Skin.TEXT);
        c.drawPath(p, fill);
        stroke.setColor(on ? Skin.TEXT : Skin.PINK);
        stroke.setStrokeWidth(2.6f * dp);
        float wx = x0 + s * 1.6f;
        if (on) {
            RectF arc = new RectF(wx - s * 0.6f, cy - s * 0.6f, wx + s * 0.6f, cy + s * 0.6f);
            c.drawArc(arc, -50, 100, false, stroke);
            arc.set(wx - s * 1.15f, cy - s * 1.15f, wx + s * 1.15f, cy + s * 1.15f);
            c.drawArc(arc, -50, 100, false, stroke);
        } else {
            c.drawLine(wx, cy - s * 0.55f, wx + s * 1.0f, cy + s * 0.55f, stroke);
            c.drawLine(wx + s * 1.0f, cy - s * 0.55f, wx, cy + s * 0.55f, stroke);
        }
    }
}
