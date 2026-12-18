package app.roadrage.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import app.roadrage.core.Badge;
import app.roadrage.core.BingoCard;
import app.roadrage.core.CarColour;
import app.roadrage.core.Game;
import app.roadrage.core.HudLayout;
import app.roadrage.core.Track;

/** Draws the game on top of the camera picture (or the pretend road in demo mode). */
final class GameView extends View {
    interface Listener {
        void onTapImage(float nx, float ny);
        /** The close button: the activity pauses the round and asks with showConfirm (RR-011). */
        void onClosePressed();
        /** A button on the "end this trip?" card. */
        void onConfirmChoice(boolean endTrip);
        /** The last five seconds of a round, once a second, for a tick sound. */
        void onCountdownTick(int secondsLeft);
        /** A button on the end-of-trip screen. */
        void onResultsChoice(boolean playAgain);
    }

    /** What the end-of-trip screen shows. */
    static final class Results {
        int score, catches, bestStreak, bestScore;
        boolean record;
        List<Badge> badges = new ArrayList<>();
    }

    /** What the view needs from the activity each frame. */
    interface State {
        Object lock();
        Game game();
        List<Track> tracks();
        DemoTraffic demo(); // null in camera mode
        int collectionTotal();
    }

    private static final class Bit { float vx, vy, spin, size; int colour; boolean star; }

    private static final class Effect {
        Track track; float x, y; CarColour colour; int points; long start;
        float lastX, lastY, lastSize;
        Bit[] bits;
        boolean landed;
    }

    private static final class Ripple { float x, y; long start; }

    private final float dp;
    private final Skin skin;
    private final Scene scene;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final List<Effect> effects = new ArrayList<>();
    private final List<Ripple> ripples = new ArrayList<>();
    private State state;
    private Listener listener;
    private String message;
    private long messageStart, messageUntil;
    private boolean running;

    // Where the image sits on the view (centre-cropped to fill it).
    private float offX, offY, dispW, dispH;
    private int imageW = 16, imageH = 9;
    // Space to keep the HUD out of: the camera cutout and any system bars showing.
    private int insetL, insetT, insetR, insetB;

    // HUD animation state.
    private CarColour lastTarget;
    private long targetSince;
    private float shownScore = -1;
    private long lastFrame;
    private long scoreBumpAt = -10_000;
    private float scoreX, scoreY;            // where flying points land
    private float bingoRight;                // keeps the message clear of the bingo card

    // Reduced motion: the phone's "Remove animations" setting (RR-012).
    private final boolean calm;
    private final A11y a11y;
    // Panels on the HUD. Taps on them don't reach the cars behind (RR-011).
    private final RectF[] hud = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};
    private static final int HUD_SCORE = 0, HUD_STREAK = 1, HUD_CARD = 2, HUD_GARAGE = 3, HUD_BINGO = 4, HUD_TOAST = 5;
    private final RectF closeHit = new RectF();
    private String saysScore = "", saysTarget = "", saysGarage = "", saysBingo = "";
    private LinearGradient vignetteTop, vignetteBottom;
    private int vignetteH;

    GameView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        skin = new Skin(dp);
        scene = new Scene(skin);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        calm = Ui.reducedMotion(context);
        a11y = new A11y(this);
    }

    @Override public boolean dispatchHoverEvent(MotionEvent e) {
        return a11y.onHover(e) || super.dispatchHoverEvent(e);
    }

    /** A clock for wobbles and pulses: stands still when animations are turned off. */
    private long wave(long now) { return calm ? 0 : now; }

    void setState(State state, Listener listener) { this.state = state; this.listener = listener; }

    /** Tells the view the upright image size so boxes line up with the picture. */
    void setImageSize(int w, int h) {
        imageW = Math.max(1, w);
        imageH = Math.max(1, h);
        layoutImage();
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
        int[] s = Ui.safeInsets(in);
        insetL = s[0]; insetT = s[1]; insetR = s[2]; insetB = s[3];
        return super.onApplyWindowInsets(in);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { layoutImage(); }

    private void layoutImage() {
        float vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0) return;
        if (state != null && state.demo() != null) {
            offX = 0; offY = 0; dispW = vw; dispH = vh;
            return;
        }
        float scale = Math.max(vw / imageW, vh / imageH);
        dispW = imageW * scale;
        dispH = imageH * scale;
        offX = (vw - dispW) / 2f;
        offY = (vh - dispH) / 2f;
    }

    float[] displayRect() { return new float[]{offX, offY, dispW, dispH}; }

    void start() {
        running = true;
        postInvalidateOnAnimation();
    }

    void stop() { running = false; }

    void showMessage(String m, long ms) {
        long now = SystemClock.uptimeMillis();
        if (message == null || now >= messageUntil || !m.equals(message)) messageStart = now;
        message = m;
        messageUntil = now + ms;
    }

    private Badge badge;
    private long badgeStart;
    private Results results;
    private long resultsStart;
    private final RectF againHit = new RectF(), doneHit = new RectF();
    private final RectF keepHit = new RectF(), endHit = new RectF();
    private boolean confirm;
    private long confirmStart;
    private int pressedButton; // 1 play again, 2 done, 3 keep playing, 4 end trip, 5 close
    private int lastTickSecs = -1;
    private int pendingTick = -1;

    /** Shows the end-of-trip screen over the game. */
    void showResults(Results r) {
        confirm = false;
        results = r;
        resultsStart = SystemClock.uptimeMillis();
        message = null;
        badge = null;
        postInvalidateOnAnimation();
    }

    /** Asks "end this trip?" with Keep playing first, so a stray tap on the close button costs nothing. */
    void showConfirm() {
        if (results != null) return;
        confirm = true;
        confirmStart = SystemClock.uptimeMillis();
        pressedButton = 0;
        postInvalidateOnAnimation();
    }

    void hideConfirm() { confirm = false; invalidate(); }

    boolean isConfirming() { return confirm; }

    /** Shows a badge banner for a few seconds. */
    void showBadge(Badge b) {
        badge = b;
        badgeStart = SystemClock.uptimeMillis();
    }

    /** colour null means a golden car. */
    void addCapture(Track track, CarColour colour, int points, float nx, float ny) {
        Effect e = new Effect();
        e.track = track; e.colour = colour; e.points = points; e.x = nx; e.y = ny;
        e.start = SystemClock.uptimeMillis();
        Random r = new Random(e.start * 31 + points);
        int n = colour == null ? 40 : 28;
        e.bits = new Bit[n];
        int own = colour == null ? Skin.GOLD : (colour.argb | 0xFF000000);
        for (int i = 0; i < n; i++) {
            Bit b = new Bit();
            double a = -Math.PI / 2 + (r.nextFloat() - 0.5f) * Math.PI * 1.7;
            float speed = (260 + r.nextFloat() * 420) * dp;
            b.vx = (float) Math.cos(a) * speed;
            b.vy = (float) Math.sin(a) * speed;
            b.spin = (r.nextFloat() - 0.5f) * 900f;
            b.size = (7 + r.nextFloat() * 7) * dp;
            b.star = i % 5 == 0;
            b.colour = i % 4 == 0 ? own : Skin.CONFETTI[r.nextInt(Skin.CONFETTI.length)];
            e.bits[i] = b;
        }
        effects.add(e);
    }

    void addRipple(float nx, float ny) {
        Ripple r = new Ripple();
        r.x = nx; r.y = ny; r.start = SystemClock.uptimeMillis();
        ripples.add(r);
    }

    private float vx(float nx) { return offX + nx * dispW; }
    private float vy(float ny) { return offY + ny * dispH; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (listener == null) return true;
        int action = e.getActionMasked();
        float x = e.getX(), y = e.getY();
        if (results != null || confirm) {
            int hit = results != null ? (againHit.contains(x, y) ? 1 : doneHit.contains(x, y) ? 2 : 0)
                    : (keepHit.contains(x, y) ? 3 : endHit.contains(x, y) ? 4 : 0);
            if (action == MotionEvent.ACTION_DOWN) pressedButton = hit;
            else if (action == MotionEvent.ACTION_MOVE) { if (hit != pressedButton) pressedButton = 0; }
            else if (action == MotionEvent.ACTION_UP) {
                long shown = results != null ? resultsStart : confirmStart;
                boolean ready = SystemClock.uptimeMillis() - shown > (results != null ? 700 : 300); // no accidental taps
                if (hit != 0 && hit == pressedButton && ready) {
                    performClick();
                    choose(hit);
                }
                pressedButton = 0;
            } else if (action == MotionEvent.ACTION_CANCEL) pressedButton = 0;
            invalidate();
            return true;
        }
        // The close button works like any button: press, then let go on it. Sliding off cancels.
        boolean onClose = closeHit.contains(x, y);
        if (action == MotionEvent.ACTION_DOWN && onClose) { pressedButton = 5; invalidate(); return true; }
        if (pressedButton == 5) {
            if (action == MotionEvent.ACTION_MOVE) { if (!onClose) { pressedButton = 0; invalidate(); } }
            else if (action == MotionEvent.ACTION_UP) {
                pressedButton = 0;
                if (onClose) { performClick(); listener.onClosePressed(); }
                invalidate();
            } else if (action == MotionEvent.ACTION_CANCEL) { pressedButton = 0; invalidate(); }
            return true;
        }
        if (action != MotionEvent.ACTION_DOWN) return true;
        for (RectF r : hud) if (r.contains(x, y)) return true; // the panel covers the car behind it
        if (dispW > 0 && dispH > 0) listener.onTapImage((x - offX) / dispW, (y - offY) / dispH);
        return true;
    }

    private void choose(int hit) {
        switch (hit) {
            case 1: listener.onResultsChoice(true); break;
            case 2: listener.onResultsChoice(false); break;
            case 3: confirm = false; listener.onConfirmChoice(false); break;
            case 4: confirm = false; listener.onConfirmChoice(true); break;
            case 5: listener.onClosePressed(); break;
            default: break;
        }
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override protected void onDraw(Canvas canvas) {
        if (state == null) return;
        long now = SystemClock.uptimeMillis();
        if (dispW == 0) layoutImage();
        DemoTraffic demo = state.demo();
        for (RectF r : hud) r.setEmpty();
        closeHit.setEmpty();
        if (results != null) {
            // The trip is over and the camera is off (RR-010): the street is drawn, not filmed.
            synchronized (state.lock()) { scene.draw(canvas, getWidth(), getHeight(), demo, now); }
            drawResults(canvas, now);
        } else {
            synchronized (state.lock()) {
                Game game = state.game();
                if (demo != null) drawDemoRoad(canvas, demo, now);
                else drawCameraVignette(canvas);
                for (Track t : state.tracks()) drawTrack(canvas, t, game.target(), now);
                drawEffects(canvas, now);
                drawHud(canvas, game, now);
            }
            if (confirm) drawConfirm(canvas, now);
        }
        lastFrame = now;
        if (pendingTick >= 0 && listener != null) {
            int t = pendingTick;
            pendingTick = -1;
            if (!confirm) listener.onCountdownTick(t);
        }
        describe();
        // Once the end-of-trip card has finished arriving, stop redrawing until something changes.
        boolean settled = results != null && now - resultsStart > (results.record && !calm ? 6000 : 2600);
        if (running && !settled) postInvalidateOnAnimation();
    }

    /** What a screen reader says for each part of the screen (RR-012). */
    private void describe() {
        a11y.begin();
        if (results != null) {
            Results r = results;
            a11y.add(1, new RectF(0, 0, getWidth(), getHeight() * 0.7f), (r.record ? "New best score! " : "Trip over. ")
                    + r.score + (r.score == 1 ? " point. " : " points. ") + r.catches + (r.catches == 1 ? " car caught. " : " cars caught. ")
                    + "Best run " + r.bestStreak + ". Best score " + r.bestScore + "."
                    + (r.badges.isEmpty() ? "" : " Badges won: " + badgeNames(r.badges) + "."), null);
            a11y.add(2, againHit, "Play again", new Runnable() { @Override public void run() { choose(1); } });
            a11y.add(3, doneHit, "Done", new Runnable() { @Override public void run() { choose(2); } });
        } else if (confirm) {
            a11y.add(4, keepHit, "Keep playing", new Runnable() { @Override public void run() { choose(3); } });
            a11y.add(5, endHit, "End trip", new Runnable() { @Override public void run() { choose(4); } });
        } else {
            if (!hud[HUD_SCORE].isEmpty()) a11y.add(6, hud[HUD_SCORE], saysScore, null);
            if (!hud[HUD_CARD].isEmpty()) a11y.add(7, hud[HUD_CARD], saysTarget, null);
            if (!hud[HUD_GARAGE].isEmpty()) a11y.add(8, hud[HUD_GARAGE], saysGarage, null);
            if (!closeHit.isEmpty()) a11y.add(9, closeHit, "End trip", new Runnable() { @Override public void run() { choose(5); } });
            if (!hud[HUD_BINGO].isEmpty()) a11y.add(10, hud[HUD_BINGO], saysBingo, null);
        }
        a11y.end();
    }

    private static String badgeNames(List<Badge> badges) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < badges.size(); i++) b.append(i == 0 ? "" : ", ").append(badges.get(i).title);
        return b.toString();
    }

    // ---------------------------------------------------------------- scene

    /** Darkens the top of the camera picture a little so the HUD stays easy to read. */
    private void drawCameraVignette(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (vignetteTop == null || vignetteH != h) { // made once per screen size, not every frame
            vignetteH = h;
            vignetteTop = new LinearGradient(0, 0, 0, 110 * dp, 0x66000000, 0x00000000, Shader.TileMode.CLAMP);
            vignetteBottom = new LinearGradient(0, h - 90 * dp, 0, h, 0x00000000, 0x55000000, Shader.TileMode.CLAMP);
        }
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
        fill.setShader(vignetteTop);
        c.drawRect(0, 0, w, 110 * dp, fill);
        fill.setShader(vignetteBottom);
        c.drawRect(0, h - 90 * dp, w, h, fill);
        fill.setShader(null);
    }

    private void drawDemoRoad(Canvas c, DemoTraffic demo, long now) {
        scene.draw(c, getWidth(), getHeight(), demo, now);
    }

    // ---------------------------------------------------------------- cars

    private void drawTrack(Canvas c, Track t, CarColour target, long now) {
        if (t.getMissedFrames() > 2) return;
        float l = vx(t.box.left), top = vy(t.box.top), r = vx(t.box.right), b = vy(t.box.bottom);
        float cx = (l + r) / 2f, cy = (top + b) / 2f, small = Math.min(r - l, b - top);
        CarColour colour = t.colour();
        if (t.caught) {
            fill.setShader(null);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(Skin.alpha(colour.argb | 0xFF000000, 0.28f));
            rect.set(l, top, r, b);
            c.drawRoundRect(rect, 14 * dp, 14 * dp, fill);
            skin.stickerStar(c, cx, cy, Math.max(16 * dp, small * 0.26f), Skin.YELLOW);
            if (!celebrating(t, now)) tag(c, "CAUGHT", cx, top - 8 * dp, Skin.TEAL, Skin.INK);
            return;
        }
        if (!t.isConfirmed()) return;
        if (t.golden) {
            float glow = (float) (0.5 + 0.5 * Math.sin(wave(now) / 140.0));
            skin.glow(c, cx, cy, Math.max(r - l, b - top) * (0.75f + 0.1f * glow), Skin.GOLD, 1f);
            brackets(c, l, top, r, b, Skin.GOLD, (4.5f + 1.5f * glow) * dp, 1f);
            // Sparkles orbiting the car.
            for (int i = 0; i < 5; i++) {
                double a = wave(now) / 520.0 + i * Math.PI * 2 / 5;
                float sx = cx + (float) Math.cos(a) * (r - l) * 0.55f, sy = cy + (float) Math.sin(a) * (b - top) * 0.62f;
                float s = (6 + 4 * (float) Math.sin(wave(now) / 110.0 + i)) * dp;
                skin.sparkle(c, sx, sy, s, i % 2 == 0 ? 0xFFFFFFFF : Skin.YELLOW);
            }
            tag(c, "GOLDEN CAR!", cx, top - 8 * dp, Skin.GOLD, Skin.INK);
            return;
        }
        // A pale car that could be White or Grey in hard sun shows as the colour asked for.
        boolean isTarget = target != null && t.matches(target);
        if (isTarget) colour = target;
        int own = colour.argb | 0xFF000000;
        if (!isTarget) {
            brackets(c, l, top, r, b, 0xFFFFFFFF, 2.5f * dp, 0.55f);
            colourDot(c, l + 10 * dp, top + 10 * dp, own, 0.85f);
            return;
        }
        float pulse = (float) (0.5 + 0.5 * Math.sin(wave(now) / 170.0));
        brackets(c, l, top, r, b, own, (4.5f + 1.5f * pulse) * dp, 1f);
        colourDot(c, l + 11 * dp, top + 11 * dp, own, 1f);
        // A reticle in the middle, where a direct hit lands.
        float rr = Math.max(14 * dp, small * 0.17f) * (0.92f + 0.12f * pulse);
        stroke.setShader(null);
        stroke.setColor(Skin.alpha(Skin.INK, 0.6f));
        stroke.setStrokeWidth(5.5f * dp);
        c.drawCircle(cx, cy, rr, stroke);
        stroke.setColor(0xFFFFFFFF);
        stroke.setStrokeWidth(3 * dp);
        c.drawCircle(cx, cy, rr, stroke);
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + wave(now) / 900.0;
            float x0 = cx + (float) Math.cos(a) * rr * 0.55f, y0 = cy + (float) Math.sin(a) * rr * 0.55f;
            float x1 = cx + (float) Math.cos(a) * rr * 1.35f, y1 = cy + (float) Math.sin(a) * rr * 1.35f;
            c.drawLine(x0, y0, x1, y1, stroke);
        }
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, 3 * dp, fill);
    }

    /** True while this car's points are still popping up over it. */
    private boolean celebrating(Track t, long now) {
        for (Effect e : effects) if (e.track == t && now - e.start < 800) return true;
        return false;
    }

    /** Rounded corner brackets round a car, with a dark edge so they show on any picture. */
    private void brackets(Canvas c, float l, float t, float r, float b, int colour, float width, float alpha) {
        float k = Math.min(r - l, b - t) * 0.26f, rad = Math.min(k * 0.6f, 12 * dp);
        path.reset();
        path.moveTo(l, t + k); path.lineTo(l, t + rad); path.quadTo(l, t, l + rad, t); path.lineTo(l + k, t);
        path.moveTo(r - k, t); path.lineTo(r - rad, t); path.quadTo(r, t, r, t + rad); path.lineTo(r, t + k);
        path.moveTo(r, b - k); path.lineTo(r, b - rad); path.quadTo(r, b, r - rad, b); path.lineTo(r - k, b);
        path.moveTo(l + k, b); path.lineTo(l + rad, b); path.quadTo(l, b, l, b - rad); path.lineTo(l, b - k);
        stroke.setShader(null);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(Skin.alpha(Skin.INK, 0.55f * alpha));
        stroke.setStrokeWidth(width + 3 * dp);
        c.drawPath(path, stroke);
        stroke.setColor(Skin.alpha(colour, alpha));
        stroke.setStrokeWidth(width);
        c.drawPath(path, stroke);
    }

    private void colourDot(Canvas c, float x, float y, int colour, float alpha) {
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Skin.alpha(Skin.INK, alpha));
        c.drawCircle(x, y, 8 * dp, fill);
        fill.setColor(Skin.alpha(0xFFFFFFFF, alpha));
        c.drawCircle(x, y, 6.5f * dp, fill);
        fill.setColor(Skin.alpha(colour, alpha));
        c.drawCircle(x, y, 5 * dp, fill);
    }

    /** A small pill label above a car. */
    private void tag(Canvas c, String s, float cx, float bottom, int bg, int fg) {
        float tw = skin.measure(s, 13, Skin.HEAVY);
        float h = 24 * dp;
        skin.pill(c, cx - tw / 2 - 11 * dp, bottom - h, cx + tw / 2 + 11 * dp, bottom, bg, 1f);
        skin.label(c, s, cx, bottom - 7.5f * dp, 13, fg, Skin.HEAVY, Paint.Align.CENTER);
    }

    // ---------------------------------------------------------------- effects

    /** With animations off: the points show over the car, then the score changes. No flash or confetti. */
    private void drawCalmEffect(Canvas c, Effect e, float age, long now) {
        if (age >= 0.9f) { e.landed = true; return; }
        float cx, cy, size;
        if (e.track != null && e.track.getMissedFrames() <= 2) {
            cx = vx(e.track.box.centerX()); cy = vy(e.track.box.centerY());
            size = Math.max(vx(e.track.box.right) - vx(e.track.box.left), vy(e.track.box.bottom) - vy(e.track.box.top));
        } else { cx = vx(e.x); cy = vy(e.y); size = 120 * dp; }
        skin.sticker(c, "+" + e.points, cx, cy - size * 0.55f + 14 * dp, 40, e.colour == null ? Skin.GOLD : Skin.YELLOW, Paint.Align.CENTER, 1f);
    }

    private void drawEffects(Canvas c, long now) {
        Iterator<Effect> it = effects.iterator();
        while (it.hasNext()) {
            Effect e = it.next();
            float age = (now - e.start) / 1000f;
            if (calm) { drawCalmEffect(c, e, age, now); if (age > 1.0f) { e.landed = true; it.remove(); } continue; }
            if (age > 1.6f) {
                if (!e.landed) scoreBumpAt = now;
                it.remove();
                continue;
            }
            if (e.track != null && e.track.getMissedFrames() <= 2) {
                e.lastX = vx(e.track.box.centerX()); e.lastY = vy(e.track.box.centerY());
                e.lastSize = Math.max(vx(e.track.box.right) - vx(e.track.box.left), vy(e.track.box.bottom) - vy(e.track.box.top));
            } else if (e.lastSize == 0) {
                e.lastX = vx(e.x); e.lastY = vy(e.y); e.lastSize = 120 * dp;
            }
            float cx = e.lastX, cy = e.lastY, size = e.lastSize;
            int ec = e.colour == null ? Skin.GOLD : (e.colour.argb | 0xFF000000);

            // A bright flash, then a ring that snaps shut on the car.
            if (age < 0.3f) {
                float f = age / 0.3f;
                skin.glow(c, cx, cy, size * (0.6f + 0.9f * f), 0xFFFFFFFF, 1f - f);
            }
            float ringT = Math.min(1f, age / 0.4f);
            float ringA = 1f - Math.max(0f, age - 0.4f) / 0.35f;
            if (ringA > 0) {
                stroke.setShader(null);
                stroke.setColor(Skin.alpha(ec, ringA));
                stroke.setStrokeWidth((12f - 7f * ringT) * dp);
                c.drawCircle(cx, cy, size * (1.3f - 0.75f * Skin.easeOut(ringT)), stroke);
                stroke.setColor(Skin.alpha(0xFFFFFFFF, ringA * 0.8f));
                stroke.setStrokeWidth(2.5f * dp);
                c.drawCircle(cx, cy, size * (1.3f - 0.75f * Skin.easeOut(ringT)) + 7 * dp, stroke);
            }
            // Confetti bursting out of the car and falling.
            float ct = Math.max(0f, age - 0.08f);
            float fade = age > 1.1f ? Math.max(0f, 1f - (age - 1.1f) / 0.5f) : 1f;
            for (Bit b : e.bits) {
                float x = cx + b.vx * ct * (1f - ct * 0.35f);
                float y = cy + b.vy * ct + 700 * dp * ct * ct;
                if (b.star) skin.star(c, x, y, b.size * 0.7f, Skin.alpha(b.colour, fade));
                else skin.confetti(c, x, y, b.size, b.spin * ct, b.colour, fade);
            }
            // The points pop up over the car, then fly to the score.
            String pts = "+" + e.points;
            float popT = Math.min(1f, age / 0.35f);
            float scale = Skin.pop(popT);
            float px = cx, py = cy - size * 0.55f;
            float flyT = Math.max(0f, (age - 0.75f) / 0.5f);
            if (flyT > 0f) {
                float k = Skin.easeOut(Math.min(1f, flyT));
                k = k * k;
                px = px + (scoreX - px) * k;
                py = py + (scoreY - py) * k;
                scale *= 1f - 0.55f * k;
            }
            if (flyT >= 1f) {
                if (!e.landed) { e.landed = true; scoreBumpAt = now; }
            } else {
                c.save();
                c.scale(scale, scale, px, py);
                skin.sticker(c, pts, px, py + 14 * dp, 40, e.colour == null ? Skin.GOLD : Skin.YELLOW, Paint.Align.CENTER, 1f);
                c.restore();
            }
        }
        Iterator<Ripple> rit = ripples.iterator();
        while (rit.hasNext()) {
            Ripple r = rit.next();
            float age = (now - r.start) / 450f;
            if (age > 1f) { rit.remove(); continue; }
            stroke.setShader(null);
            stroke.setColor(Skin.alpha(0xFFFFFFFF, 0.85f * (1f - age)));
            stroke.setStrokeWidth(3.5f * dp * (1f - age * 0.5f));
            c.drawCircle(vx(r.x), vy(r.y), (12 + 34 * Skin.easeOut(age)) * dp, stroke);
        }
    }

    // ---------------------------------------------------------------- HUD

    private void drawHud(Canvas c, Game game, long now) {
        int w = getWidth();
        CarColour target = game.target();
        if (target == null) return;
        if (target != lastTarget) { lastTarget = target; targetSince = now; }
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1000f);
        if (shownScore < 0 || shownScore > game.score()) shownScore = game.score();
        else if (shownScore < game.score() && isLanded()) {
            shownScore += Math.max(1f, (game.score() - shownScore) * Math.min(1f, dt * 10f));
            if (shownScore > game.score()) shownScore = game.score();
        }

        float left = insetL + 14 * dp, right = w - insetR - 14 * dp, top = insetT + 12 * dp;
        float midX = (left + right) / 2f;
        float scoreRight = drawScore(c, game, left, top, now);
        float garageLeft = drawGarage(c, right, top);
        // The target card sits in the room between the score and the garage, narrower on
        // wide-but-short screens such as 16:9 phones so the three never overlap.
        // The card is centred on the screen where it fits, and slides toward the roomier
        // side where it doesn't (RR-018), with room kept for its last-seconds shake.
        float[] card = HudLayout.targetCard(scoreRight, garageLeft, midX, 330 * dp, 12 * dp, 3 * dp);
        drawTargetCard(c, game, target, card[0], card[1], top, now);
        drawBingo(c, game.bingo());
        // The badge ribbon and messages share the strip along the bottom, away from the cars.
        if (!drawBadge(c, midX, now)) drawMessage(c, midX, now);
    }

    /** True once no points are still on their way to the score. */
    private boolean isLanded() {
        for (Effect e : effects) if (!e.landed) return false;
        return true;
    }

    /** Draws the score pill and returns its right edge. */
    private float drawScore(Canvas c, Game game, float left, float top, long now) {
        String s = String.valueOf((int) shownScore);
        float numW = skin.measure(s, 26, Skin.HEAVY);
        float h = 52 * dp, w = Math.max(118 * dp, 58 * dp + numW + 18 * dp);
        float bump = !calm && now - scoreBumpAt < 350 ? 1f + 0.12f * (float) Math.sin(Math.PI * (now - scoreBumpAt) / 350.0) : 1f;
        c.save();
        c.scale(bump, bump, left + h / 2f, top + h / 2f);
        skin.panel(c, left, top, left + w, top + h, h / 2f, 1f);
        skin.stickerStar(c, left + h / 2f, top + h / 2f + 1 * dp, 15 * dp, Skin.YELLOW);
        skin.label(c, s, left + 52 * dp, top + 30 * dp, 26, Skin.TEXT, Skin.HEAVY, Paint.Align.LEFT);
        skin.label(c, "POINTS", left + 52 * dp, top + 44 * dp, 9.5f, Skin.MUTED, Skin.BOLD, Paint.Align.LEFT);
        c.restore();
        hud[HUD_SCORE].set(left, top, left + w, top + h);
        saysScore = game.score() + (game.score() == 1 ? " point" : " points")
                + (game.streak() >= 2 ? ", " + game.streak() + " in a row" : "");
        scoreX = left + h / 2f;
        scoreY = top + h / 2f;
        int streak = game.streak();
        if (streak >= 2) {
            String t = streak + " IN A ROW";
            float tw = skin.measure(t, 13, Skin.HEAVY);
            float y0 = top + h + 8 * dp, ph = 30 * dp;
            float wob = (float) Math.sin(wave(now) / 160.0) * 1.5f * dp;
            skin.pill(c, left, y0 + wob, left + tw + 46 * dp, y0 + ph + wob, Skin.PINK, 1f);
            hud[HUD_STREAK].set(left, y0, left + tw + 46 * dp, y0 + ph);
            flame(c, left + 18 * dp, y0 + ph / 2f + wob, 10 * dp, now);
            skin.label(c, t, left + 32 * dp, y0 + 20 * dp + wob, 13, Skin.TEXT, Skin.HEAVY, Paint.Align.LEFT);
        }
        return left + w;
    }

    private void flame(Canvas c, float cx, float cy, float r, long now) {
        float flick = (float) Math.sin(wave(now) / 70.0) * 0.08f;
        drawFlame(c, cx, cy, r * (1f + flick), 0xFFFFE066);
        drawFlame(c, cx, cy + r * 0.25f, r * 0.55f, 0xFFFFFFFF);
    }

    private void drawFlame(Canvas c, float cx, float cy, float r, int colour) {
        path.reset();
        path.moveTo(cx, cy - r * 1.15f);
        path.cubicTo(cx + r * 0.9f, cy - r * 0.3f, cx + r * 0.85f, cy + r * 0.9f, cx, cy + r * 0.9f);
        path.cubicTo(cx - r * 0.85f, cy + r * 0.9f, cx - r * 0.9f, cy - r * 0.1f, cx - r * 0.25f, cy - r * 0.45f);
        path.quadTo(cx - r * 0.1f, cy - r * 0.05f, cx + r * 0.05f, cy - r * 0.2f);
        path.close();
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(colour);
        c.drawPath(path, fill);
    }

    private void drawTargetCard(Canvas c, Game game, CarColour target, float midX, float cardW, float top, long now) {
        long msLeft = game.msLeft(SystemClock.elapsedRealtime());
        float frac = msLeft / (float) Game.ROUND_MS;
        boolean hurry = msLeft > 0 && msLeft <= 5_000;
        float cardH = 80 * dp;
        float shake = hurry && !calm ? (float) Math.sin(now / 35.0) * 2.2f * dp * (1f - msLeft / 5000f + 0.3f) : 0f;
        float l = midX - cardW / 2f + shake, r = l + cardW;
        float intro = calm ? 1f : Skin.pop(Math.min(1f, (now - targetSince) / 420f));
        c.save();
        c.scale(0.7f + 0.3f * intro, 0.7f + 0.3f * intro, midX, top);
        skin.panel(c, l, top, r, top + cardH, 22 * dp, 1f);
        int own = target.argb | 0xFF000000;
        // A strip of the target colour down the left edge.
        skin.carBadge(c, l + 42 * dp, top + 36 * dp, 28 * dp, own, 1f);
        float tx = l + 82 * dp;
        skin.text.setLetterSpacing(0.18f);
        skin.label(c, "CATCH A", tx, top + 25 * dp, 11, Skin.MUTED, Skin.BOLD, Paint.Align.LEFT);
        skin.text.setLetterSpacing(0f);
        String name = target.label.toUpperCase() + " CAR";
        float size = 25;
        while (size > 16 && skin.measure(name, size, Skin.HEAVY) > cardW - 82 * dp - 84 * dp) size -= 1;
        skin.label(c, name, tx, top + 53 * dp, size, Skin.TEXT, Skin.HEAVY, Paint.Align.LEFT);
        // Points coin, or in the last five seconds a red countdown in its place, so the
        // countdown stays in the card and off the cars below.
        String pts = "+" + game.pointsFor(target);
        float pw = Math.max(56 * dp, skin.measure(pts, 18, Skin.HEAVY) + 24 * dp);
        if (hurry) {
            int secs = (int) Math.ceil(msLeft / 1000.0);
            float beat = 1f - ((msLeft % 1000) / 1000f);
            float s = calm ? 1f : 1f + 0.18f * (1f - Skin.easeOut(Math.min(1f, beat * 2.5f)));
            float ccx = r - 16 * dp - pw / 2f, ccy = top + 34 * dp;
            c.save();
            c.scale(s, s, ccx, ccy);
            skin.pill(c, r - 16 * dp - pw, top + 14 * dp, r - 16 * dp, top + 54 * dp, Skin.RED, 1f);
            skin.label(c, String.valueOf(secs), ccx, top + 44 * dp, 28, Skin.TEXT, Skin.HEAVY, Paint.Align.CENTER);
            c.restore();
        } else {
            skin.pill(c, r - 16 * dp - pw, top + 18 * dp, r - 16 * dp, top + 50 * dp, Skin.YELLOW, 1f);
            skin.label(c, pts, r - 16 * dp - pw / 2f, top + 41 * dp, 18, Skin.INK, Skin.HEAVY, Paint.Align.CENTER);
        }
        // Timer bar.
        float bl = l + 82 * dp, br = r - 16 * dp, by = top + cardH - 15 * dp, bh = 7 * dp;
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x33FFFFFF);
        rect.set(bl, by, br, by + bh);
        c.drawRoundRect(rect, bh / 2, bh / 2, fill);
        int barColour = frac > 0.5f ? Skin.mix(0xFFFFD23F, 0xFF55E07A, (frac - 0.5f) * 2f)
                : Skin.mix(0xFFFF5A5A, 0xFFFFD23F, Math.max(0f, (frac - 0.17f) / 0.33f));
        if (hurry && !calm && (now / 180) % 2 == 0) barColour = 0xFFFFFFFF;
        fill.setColor(barColour);
        rect.set(bl, by, bl + Math.max(bh, (br - bl) * frac), by + bh);
        if (frac > 0) c.drawRoundRect(rect, bh / 2, bh / 2, fill);
        c.restore();
        hud[HUD_CARD].set(l, top, r, top + cardH);
        saysTarget = "Catch a " + target.label.toLowerCase() + " car, worth " + game.pointsFor(target)
                + (game.pointsFor(target) == 1 ? " point" : " points");
        int secsNow = hurry ? (int) Math.ceil(msLeft / 1000.0) : -1;
        if (secsNow != lastTickSecs) {
            if (secsNow > 0 && !game.isPaused()) pendingTick = secsNow;
            lastTickSecs = secsNow;
        }
    }

    /** Draws the close button and the garage pill, and returns the pill's left edge. */
    private float drawGarage(Canvas c, float right, float top) {
        float closeR = 24 * dp; // 48 dp across
        float cx = right - closeR, cy = top + 26 * dp;
        float press = pressedButton == 5 ? 0.9f : 1f;
        c.save();
        c.scale(press, press, cx, cy);
        skin.closeButton(c, cx, cy, closeR);
        c.restore();
        closeHit.set(cx - closeR - 6 * dp, cy - closeR - 6 * dp, cx + closeR + 6 * dp, cy + closeR + 6 * dp);
        String n = String.valueOf(state.collectionTotal());
        float nw = Math.max(skin.measure(n, 20, Skin.HEAVY), skin.measure("CARS CAUGHT", 9.5f, Skin.BOLD));
        float h = 52 * dp, w = 64 * dp + nw + 18 * dp;
        float r = cx - closeR - 10 * dp, l = r - w;
        skin.panel(c, l, top, r, top + h, h / 2f, 1f);
        float carW = 44 * dp, carH = carW / Skin.aspectOf(Skin.HATCH);
        skin.car(c, l + 12 * dp, top + 12 * dp, l + 12 * dp + carW, top + 12 * dp + carH, 0xFF6C8CFF, Skin.HATCH, false);
        skin.label(c, n, l + 64 * dp, top + 30 * dp, 20, Skin.TEXT, Skin.HEAVY, Paint.Align.LEFT);
        skin.label(c, "CARS CAUGHT", l + 64 * dp, top + 44 * dp, 9.5f, Skin.MUTED, Skin.BOLD, Paint.Align.LEFT);
        hud[HUD_GARAGE].set(l, top, r, top + h);
        saysGarage = n + " cars caught in all";
        return l;
    }

    /** A small 3 by 3 bingo card in the bottom left corner. */
    private void drawBingo(Canvas c, BingoCard card) {
        if (card == null) { bingoRight = insetL; return; }
        float cell = 28 * dp, gap = 5 * dp, pad = 10 * dp, head = 22 * dp;
        float size = 3 * cell + 2 * gap;
        float left = insetL + 14 * dp, bottom = getHeight() - insetB - 14 * dp;
        float top = bottom - size - pad * 2 - head;
        bingoRight = left + size + pad * 2;
        skin.panel(c, left, top, bingoRight, bottom, 16 * dp, 1f);
        hud[HUD_BINGO].set(left, top, bingoRight, bottom);
        StringBuilder says = new StringBuilder("Bingo card: ");
        for (int i = 0; i < 9; i++) {
            says.append(i == 0 ? "" : ", ").append(card.cell(i).label.toLowerCase());
            if (card.isMarked(i)) says.append(" caught");
        }
        saysBingo = says.toString();
        int done = 0;
        for (int i = 0; i < 9; i++) if (card.isMarked(i)) done++;
        skin.text.setLetterSpacing(0.12f);
        skin.label(c, "BINGO", left + pad, top + pad + 11 * dp, 12, Skin.YELLOW, Skin.HEAVY, Paint.Align.LEFT);
        skin.text.setLetterSpacing(0f);
        skin.label(c, done + "/9", bingoRight - pad, top + pad + 11 * dp, 11, Skin.MUTED, Skin.BOLD, Paint.Align.RIGHT);
        float gy = top + pad + head;
        for (int i = 0; i < 9; i++) {
            float x = left + pad + (i % 3) * (cell + gap);
            float y = gy + (i / 3) * (cell + gap);
            CarColour col = card.cell(i);
            int own = col.argb | 0xFF000000;
            fill.setShader(null);
            fill.setStyle(Paint.Style.FILL);
            rect.set(x, y, x + cell, y + cell);
            if (card.isMarked(i)) {
                fill.setColor(own);
                c.drawRoundRect(rect, 8 * dp, 8 * dp, fill);
                fill.setColor(0xFFFFFFFF);
                c.drawCircle(x + cell / 2f, y + cell / 2f, cell * 0.32f, fill);
                skin.tick(c, x + cell / 2f, y + cell / 2f + 0.5f * dp, cell * 0.42f, 0xFF1FA35B, 2.6f * dp);
            } else {
                fill.setColor(Skin.alpha(own, 0.32f));
                c.drawRoundRect(rect, 8 * dp, 8 * dp, fill);
                stroke.setShader(null);
                stroke.setColor(Skin.alpha(own, 0.95f));
                stroke.setStrokeWidth(2 * dp);
                rect.inset(1 * dp, 1 * dp);
                c.drawRoundRect(rect, 7 * dp, 7 * dp, stroke);
                skin.label(c, col.shortLabel(), x + cell / 2f, y + cell / 2f + 4 * dp, 11, Skin.TEXT, Skin.HEAVY, Paint.Align.CENTER);
            }
        }
    }

    /** A ribbon that pops in when a badge is earned. */
    private boolean drawBadge(Canvas c, float midX, long now) {
        if (badge == null) return false;
        float age = (now - badgeStart) / 1000f;
        if (age > 3.4f) { badge = null; return false; }
        float in = calm ? 1f : Skin.pop(Math.min(1f, age / 0.45f));
        float alpha = age > 3.0f ? (3.4f - age) / 0.4f : 1f;
        float titleW = skin.measure(badge.title, 19, Skin.HEAVY);
        float bw = Math.max(250 * dp, titleW + 92 * dp), bh = 60 * dp;
        midX = Math.max(midX, bingoRight + 14 * dp + bw / 2f);
        midX = Math.min(midX, getWidth() - insetR - 14 * dp - bw / 2f);
        float top = getHeight() - insetB - 14 * dp - bh;
        hud[HUD_TOAST].set(midX - bw / 2, top, midX + bw / 2, top + bh);
        c.save();
        c.scale(in, in, midX, top + bh / 2f);
        skin.pill(c, midX - bw / 2, top, midX + bw / 2, top + bh, Skin.YELLOW, alpha);
        // Medal.
        float mx = midX - bw / 2 + 34 * dp, my = top + bh / 2f;
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Skin.alpha(Skin.PINK, alpha));
        c.drawCircle(mx, my, 20 * dp, fill);
        fill.setColor(Skin.alpha(Skin.INK, alpha));
        c.drawCircle(mx, my, 16 * dp, fill);
        skin.star(c, mx, my + 1 * dp, 11 * dp, Skin.alpha(Skin.YELLOW, alpha));
        skin.text.setLetterSpacing(0.16f);
        skin.label(c, "NEW BADGE", mx + 30 * dp, top + 23 * dp, 10, Skin.alpha(0xFF6A4A00, alpha), Skin.BOLD, Paint.Align.LEFT);
        skin.text.setLetterSpacing(0f);
        skin.label(c, badge.title, mx + 30 * dp, top + 45 * dp, 19, Skin.alpha(Skin.INK, alpha), Skin.HEAVY, Paint.Align.LEFT);
        c.restore();
        // Sparkles round the ribbon.
        for (int i = 0; i < (calm ? 0 : 4); i++) {
            float t = (age * 1.6f + i * 0.25f) % 1f;
            float sx = midX + (i % 2 == 0 ? -1 : 1) * (bw / 2 + 6 * dp) * (0.6f + 0.4f * i / 3f);
            float sy = top + (i < 2 ? -4 * dp : bh + 4 * dp);
            skin.sparkle(c, sx, sy, 9 * dp * (float) Math.sin(Math.PI * t), Skin.alpha(0xFFFFFFFF, alpha));
        }
        return true;
    }

    private void drawMessage(Canvas c, float midX, long now) {
        if (message == null || now >= messageUntil) return;
        float alpha = Math.min(1f, (messageUntil - now) / 300f);
        float in = calm ? 1f : Skin.easeOut(Math.min(1f, (now - messageStart) / 250f));
        float tw = skin.measure(message, 16, Skin.MEDIUM);
        float h = 46 * dp, w = tw + 44 * dp;
        float maxW = getWidth() - insetR - 14 * dp - (bingoRight + 14 * dp);
        float size = 16;
        if (w > maxW) {
            size = Math.max(12f, 16f * (maxW - 44 * dp) / tw);
            tw = skin.measure(message, size, Skin.MEDIUM);
            w = tw + 44 * dp;
        }
        float cx = Math.max(midX, bingoRight + 14 * dp + w / 2f);
        cx = Math.min(cx, getWidth() - insetR - 14 * dp - w / 2f);
        float bottom = getHeight() - insetB - 18 * dp + (1f - in) * 30 * dp;
        skin.panel(c, cx - w / 2, bottom - h, cx + w / 2, bottom, h / 2f, alpha * in);
        hud[HUD_TOAST].set(cx - w / 2, bottom - h, cx + w / 2, bottom);
        skin.label(c, message, cx, bottom - h / 2f + size * 0.36f * dp, size, Skin.alpha(Skin.TEXT, alpha * in), Skin.MEDIUM, Paint.Align.CENTER);
    }

    // ---------------------------------------------------------------- end of trip

    private void drawResults(Canvas c, long now) {
        Results r = results;
        float age = (now - resultsStart) / 1000f;
        int w = getWidth(), h = getHeight();
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Skin.alpha(0xD9081120, Math.min(1f, age / 0.25f)));
        c.drawRect(0, 0, w, h, fill);
        if (r.record && !calm && age < 6f) confettiRain(c, w, h, age);

        float pw = 470 * dp, ph = 338 * dp;
        float midX = (insetL + w - insetR) / 2f, midY = (insetT + h - insetB) / 2f;
        float fit = Math.min(1f, Math.min((w - insetL - insetR - 32 * dp) / pw, (h - insetT - insetB - 20 * dp) / ph));
        float in = calm ? 1f : Skin.pop(Math.min(1f, age / 0.5f));
        float l = midX - pw / 2f, t = midY - ph / 2f;
        c.save();
        c.scale(fit * in, fit * in, midX, midY);
        skin.panel(c, l, t, l + pw, t + ph, 28 * dp, 1f);

        String title = r.record ? "NEW BEST SCORE!" : "TRIP OVER!";
        float tilt = calm ? 0f : (float) Math.sin(Math.min(age, 2.6f) * 3.0) * 1.5f;
        c.save();
        c.rotate(-2f + tilt * 0.3f, midX, t + 40 * dp);
        skin.sticker(c, title, midX, t + 52 * dp, 32, r.record ? Skin.YELLOW : Skin.TEXT, Paint.Align.CENTER, 1f);
        c.restore();

        // The score counts up.
        float countT = calm ? 1f : Skin.easeOut(Math.min(1f, Math.max(0f, age - 0.3f) / 1.1f));
        String sc = String.valueOf(Math.round(r.score * countT));
        float scw = skin.measure(sc, 54, Skin.HEAVY);
        float starX = midX - scw / 2f - 26 * dp;
        skin.stickerStar(c, starX, t + 104 * dp, 22 * dp, Skin.YELLOW);
        skin.label(c, sc, starX + 30 * dp, t + 124 * dp, 54, Skin.TEXT, Skin.HEAVY, Paint.Align.LEFT);
        skin.text.setLetterSpacing(0.2f);
        skin.label(c, "POINTS", midX, t + 144 * dp, 11, Skin.MUTED, Skin.BOLD, Paint.Align.CENTER);
        skin.text.setLetterSpacing(0f);

        // Three stat chips.
        String[][] stats = {
                {String.valueOf(r.catches), r.catches == 1 ? "CAR CAUGHT" : "CARS CAUGHT"},
                {String.valueOf(r.bestStreak), "BEST RUN"},
                {String.valueOf(r.bestScore), "BEST SCORE"}};
        float cw = 136 * dp, gap = 12 * dp, cy0 = t + 160 * dp;
        for (int i = 0; i < 3; i++) {
            float cl = midX - (3 * cw + 2 * gap) / 2f + i * (cw + gap);
            fill.setColor(0x14FFFFFF);
            rect.set(cl, cy0, cl + cw, cy0 + 54 * dp);
            c.drawRoundRect(rect, 16 * dp, 16 * dp, fill);
            skin.label(c, stats[i][0], cl + cw / 2f, cy0 + 28 * dp, 22, i == 2 && r.record ? Skin.YELLOW : Skin.TEXT, Skin.HEAVY, Paint.Align.CENTER);
            skin.label(c, stats[i][1], cl + cw / 2f, cy0 + 45 * dp, 9.5f, Skin.MUTED, Skin.BOLD, Paint.Align.CENTER);
        }

        // Badges from this trip.
        float by = t + 240 * dp;
        if (r.badges.isEmpty()) {
            skin.label(c, "Catch rarer colours and long runs to win badges", midX, by + 4 * dp, 13, Skin.MUTED, Skin.MEDIUM, Paint.Align.CENTER);
        } else {
            int n = Math.min(4, r.badges.size());
            float slot = 104 * dp;
            for (int i = 0; i < n; i++) {
                float bx = midX - (n * slot) / 2f + slot * (i + 0.5f);
                float pop = calm ? 1f : Skin.pop(Math.min(1f, Math.max(0f, age - 0.8f - i * 0.18f) / 0.4f));
                if (pop <= 0f) continue;
                c.save();
                c.scale(pop, pop, bx, by - 8 * dp);
                skin.medal(c, bx, by - 12 * dp, 14 * dp, true);
                skin.label(c, r.badges.get(i).title, bx, by + 22 * dp, 11, Skin.TEXT, Skin.BOLD, Paint.Align.CENTER);
                c.restore();
            }
            if (r.badges.size() > n) {
                skin.label(c, "+" + (r.badges.size() - n) + " more", l + pw - 22 * dp, by + 22 * dp, 11, Skin.MUTED, Skin.BOLD, Paint.Align.RIGHT);
            }
        }

        // Buttons.
        float bt = t + ph - 70 * dp, bh = 50 * dp;
        RectF again = new RectF(midX - 214 * dp, bt, midX + 14 * dp, bt + bh);
        RectF done = new RectF(midX + 28 * dp, bt, midX + 214 * dp, bt + bh);
        skin.button(c, again, "PLAY AGAIN", 18, Skin.YELLOW, Skin.INK, pressedButton == 1, 1);
        skin.button(c, done, "DONE", 18, 0xFF2A3B55, Skin.TEXT, pressedButton == 2, 0);
        c.restore();
        float k = fit * in;
        mapRect(again, midX, midY, k, againHit);
        mapRect(done, midX, midY, k, doneHit);
        atLeast48(againHit);
        atLeast48(doneHit);
    }

    /** Grows a touch area to at least 48 dp each way, round its middle, for small screens. */
    private void atLeast48(RectF r) {
        float min = 48 * dp;
        if (r.height() < min) { float cy = r.centerY(); r.top = cy - min / 2; r.bottom = cy + min / 2; }
        if (r.width() < min) { float cx = r.centerX(); r.left = cx - min / 2; r.right = cx + min / 2; }
    }

    // ---------------------------------------------------------------- end trip?

    private void drawConfirm(Canvas c, long now) {
        float age = (now - confirmStart) / 1000f;
        int w = getWidth(), h = getHeight();
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Skin.alpha(0xCC081120, Math.min(1f, age / 0.2f)));
        c.drawRect(0, 0, w, h, fill);
        float pw = 420 * dp, ph = 214 * dp;
        float midX = (insetL + w - insetR) / 2f, midY = (insetT + h - insetB) / 2f;
        float fit = Math.min(1f, Math.min((w - insetL - insetR - 32 * dp) / pw, (h - insetT - insetB - 20 * dp) / ph));
        float in = calm ? 1f : Skin.pop(Math.min(1f, age / 0.35f));
        float l = midX - pw / 2f, t = midY - ph / 2f;
        c.save();
        c.scale(fit * in, fit * in, midX, midY);
        skin.panel(c, l, t, l + pw, t + ph, 28 * dp, 1f);
        skin.sticker(c, "END THIS TRIP?", midX, t + 56 * dp, 30, Skin.TEXT, Paint.Align.CENTER, 1f);
        skin.label(c, "The cars you caught are already in your garage.", midX, t + 92 * dp, 14, Skin.MUTED, Skin.MEDIUM, Paint.Align.CENTER);
        float bt = t + ph - 82 * dp, bh = 56 * dp;
        RectF keep = new RectF(midX - 190 * dp, bt, midX + 20 * dp, bt + bh);
        RectF end = new RectF(midX + 34 * dp, bt, midX + 190 * dp, bt + bh);
        skin.button(c, keep, "KEEP PLAYING", 18, Skin.YELLOW, Skin.INK, pressedButton == 3, 1);
        skin.button(c, end, "END TRIP", 18, 0xFF2A3B55, Skin.TEXT, pressedButton == 4, 0);
        c.restore();
        float k = fit * in;
        mapRect(keep, midX, midY, k, keepHit);
        mapRect(end, midX, midY, k, endHit);
        atLeast48(keepHit);
        atLeast48(endHit);
    }

    private static void mapRect(RectF src, float px, float py, float k, RectF out) {
        out.set(px + (src.left - px) * k, py + (src.top - py) * k, px + (src.right - px) * k, py + (src.bottom - py) * k);
    }

    private void confettiRain(Canvas c, int w, int h, float age) {
        for (int i = 0; i < 46; i++) {
            Random r = new Random(i * 7919L);
            float speed = (90 + r.nextFloat() * 110) * dp;
            float x = r.nextFloat() * w + (float) Math.sin(age * 2 + i) * 18 * dp;
            float y = ((r.nextFloat() * h * 1.2f + age * speed) % (h * 1.2f)) - h * 0.1f;
            int col = Skin.CONFETTI[i % Skin.CONFETTI.length];
            if (i % 6 == 0) skin.star(c, x, y, 7 * dp, col);
            else skin.confetti(c, x, y, 12 * dp, age * 300 + i * 40, col, 1f);
        }
    }
}
