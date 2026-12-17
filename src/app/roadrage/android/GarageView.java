package app.roadrage.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;

import app.roadrage.core.Badge;
import app.roadrage.core.CarColour;

/** The garage: every colour caught so far and every badge, drawn as cards. Sits in a scroll view. */
final class GarageView extends View {
    /** What the garage shows. */
    static final class Data {
        final int[] counts = new int[CarColour.values().length];
        final boolean[] badges = new boolean[Badge.values().length];
        int total, best;
    }

    interface Listener { void onBack(); }

    private final float dp;
    private final Skin skin;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Buttons buttons = new Buttons(1);
    private Data data = new Data();
    private Listener listener;

    private static final float PAD = 22, GAP = 14, COLOUR_W = 168, COLOUR_H = 132, BADGE_W = 300, BADGE_H = 100;

    GarageView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        skin = new Skin(dp);
        a11y = new A11y(this);
    }

    private final A11y a11y;

    @Override public boolean dispatchHoverEvent(MotionEvent e) {
        return a11y.onHover(e) || super.dispatchHoverEvent(e);
    }

    void setData(Data d) { data = d; requestLayout(); invalidate(); }

    void setListener(Listener l) { listener = l; }

    private int cols(float w, float cardDp) {
        return Math.max(2, (int) ((w - 2 * PAD * dp + GAP * dp) / ((cardDp + GAP) * dp)));
    }

    /** Height needed for a given width, so the scroll view knows how far to scroll. */
    int heightFor(int w) {
        int n = CarColour.values().length, cc = cols(w, COLOUR_W);
        int rows = (n + cc - 1) / cc;
        int nb = Badge.values().length, bc = cols(w, BADGE_W);
        int brows = (nb + bc - 1) / bc;
        float h = PAD + 64 + 40 + rows * (COLOUR_H + GAP) + 40 + brows * (BADGE_H + GAP) + PAD;
        return (int) (h * dp);
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = heightFor(w);
        if (MeasureSpec.getMode(hSpec) != MeasureSpec.UNSPECIFIED) h = Math.max(h, MeasureSpec.getSize(hSpec));
        setMeasuredDimension(w, h);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int clicked = buttons.onTouch(e);
        invalidate();
        if (clicked == 0 && listener != null) { performClick(); listener.onBack(); }
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth();
        float pad = PAD * dp, gap = GAP * dp;
        float y = pad;
        a11y.begin();

        // Header: back, title, totals.
        RectF back = new RectF(pad, y + 2 * dp, pad + 120 * dp, y + 56 * dp);
        skin.button(c, back, "BACK", 16, 0xFF2A3B55, Skin.TEXT, buttons.isPressed(0), 3);
        buttons.place(0, back, 8 * dp);
        a11y.add(0, back, "Back", new Runnable() { @Override public void run() { if (listener != null) listener.onBack(); } });
        a11y.add(1, new RectF(back.right, y, w - pad, y + 64 * dp),
                "My garage. " + data.total + " cars caught. Best score " + data.best + ".", null);
        skin.sticker(c, "MY GARAGE", back.right + 22 * dp, y + 44 * dp, 34, Skin.YELLOW, Paint.Align.LEFT, 1f);
        float rx = w - pad;
        rx = chip(c, rx, y + 8 * dp, "BEST", String.valueOf(data.best));
        chip(c, rx - 10 * dp, y + 8 * dp, "CARS", String.valueOf(data.total));
        y += 64 * dp + 18 * dp;

        // Colours.
        CarColour[] all = CarColour.values();
        int found = 0;
        for (int n : data.counts) if (n > 0) found++;
        section(c, "COLOURS", found + " of " + all.length + " found", pad, y);
        y += 22 * dp;
        int cc = cols(w, COLOUR_W);
        float cw = (w - 2 * pad - gap * (cc - 1)) / cc, ch = COLOUR_H * dp;
        for (int i = 0; i < all.length; i++) {
            float l = pad + (i % cc) * (cw + gap), t = y + (i / cc) * (ch + gap);
            colourCard(c, l, t, cw, ch, all[i], data.counts[i]);
            int n = data.counts[i];
            a11y.add(10 + i, new RectF(l, t, l + cw, t + ch), all[i].label + " car, "
                    + (n == 0 ? "not caught yet" : "caught " + n + (n == 1 ? " time" : " times"))
                    + ", worth " + all[i].basePoints + (all[i].basePoints == 1 ? " point" : " points"), null);
        }
        y += ((all.length + cc - 1) / cc) * (ch + gap) + 18 * dp;

        // Badges.
        Badge[] badges = Badge.values();
        int got = 0;
        for (boolean b : data.badges) if (b) got++;
        section(c, "BADGES", got + " of " + badges.length + " won", pad, y);
        y += 22 * dp;
        int bc = cols(w, BADGE_W);
        float bw = (w - 2 * pad - gap * (bc - 1)) / bc, bh = BADGE_H * dp;
        for (int i = 0; i < badges.length; i++) {
            float l = pad + (i % bc) * (bw + gap), t = y + (i / bc) * (bh + gap);
            badgeCard(c, l, t, bw, bh, badges[i], data.badges[i]);
            a11y.add(40 + i, new RectF(l, t, l + bw, t + bh), badges[i].title + " badge, "
                    + (data.badges[i] ? "won. " : "not won yet. ") + badges[i].description, null);
        }
        a11y.end();
    }

    /** A number chip drawn leftwards from x; returns its left edge. */
    private float chip(Canvas c, float right, float top, String label, String value) {
        float vw = skin.measure(value, 22, Skin.HEAVY), lw = skin.measure(label, 10, Skin.BOLD);
        float w = Math.max(vw, lw) + 36 * dp, h = 48 * dp;
        skin.panel(c, right - w, top, right, top + h, h / 2f, 1f);
        skin.label(c, value, right - w / 2f, top + 26 * dp, 22, Skin.TEXT, Skin.HEAVY, Paint.Align.CENTER);
        skin.label(c, label, right - w / 2f, top + 40 * dp, 10, Skin.MUTED, Skin.BOLD, Paint.Align.CENTER);
        return right - w;
    }

    private void section(Canvas c, String title, String note, float x, float y) {
        skin.text.setLetterSpacing(0.16f);
        skin.label(c, title, x, y + 4 * dp, 13, Skin.YELLOW, Skin.HEAVY, Paint.Align.LEFT);
        float tw = skin.measure(title, 13, Skin.HEAVY) * 1.16f;
        skin.text.setLetterSpacing(0f);
        skin.label(c, note, x + tw + 12 * dp, y + 4 * dp, 13, Skin.MUTED, Skin.MEDIUM, Paint.Align.LEFT);
    }

    private void colourCard(Canvas c, float l, float t, float w, float h, CarColour colour, int count) {
        boolean has = count > 0;
        skin.panel(c, l, t, l + w, t + h, 18 * dp, 1f);
        int own = colour.argb | 0xFF000000;
        if (has) skin.glow(c, l + w / 2f, t + 44 * dp, w * 0.45f, own, 0.7f);
        float carW = Math.min(w * 0.7f, 120 * dp), carH = carW / Skin.aspectOf(Skin.SEDAN);
        float cx = l + w / 2f;
        skin.car(c, cx - carW / 2f, t + 50 * dp - carH / 2f, cx + carW / 2f, t + 50 * dp + carH / 2f,
                has ? own : 0xFF26364D, Skin.SEDAN, false);
        if (!has) skin.sticker(c, "?", cx, t + 58 * dp, 28, Skin.MUTED, Paint.Align.CENTER, 1f);
        skin.label(c, colour.label, l + 14 * dp, t + h - 34 * dp, 17, has ? Skin.TEXT : Skin.MUTED, Skin.HEAVY, Paint.Align.LEFT);
        skin.label(c, has ? "\u00D7 " + count : "Not caught yet", l + 14 * dp, t + h - 15 * dp, 14,
                has ? Skin.TEAL : 0xFF6F82A0, Skin.BOLD, Paint.Align.LEFT);
        String pts = "+" + colour.basePoints;
        float pw = skin.measure(pts, 13, Skin.HEAVY) + 18 * dp;
        skin.pill(c, l + w - 12 * dp - pw, t + h - 36 * dp, l + w - 12 * dp, t + h - 12 * dp,
                has ? Skin.YELLOW : 0xFF33445C, 1f);
        skin.label(c, pts, l + w - 12 * dp - pw / 2f, t + h - 19 * dp, 13, has ? Skin.INK : Skin.MUTED, Skin.HEAVY, Paint.Align.CENTER);
    }

    private void badgeCard(Canvas c, float l, float t, float w, float h, Badge b, boolean has) {
        skin.panel(c, l, t, l + w, t + h, 18 * dp, 1f);
        if (has) {
            fill.setShader(null);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(0x1FFFD23F);
            rect.set(l, t, l + w, t + h);
            c.drawRoundRect(rect, 18 * dp, 18 * dp, fill);
        }
        skin.medal(c, l + 38 * dp, t + h / 2f - 6 * dp, 20 * dp, has);
        float tx = l + 74 * dp, tw = w - 74 * dp - 14 * dp;
        skin.label(c, b.title, tx, t + 30 * dp, 18, has ? Skin.YELLOW : Skin.TEXT, Skin.HEAVY, Paint.Align.LEFT);
        // Bigger words than before (RR review): 14 dp, up to three lines.
        List<String> lines = skin.wrap(b.description, tw, 14f, Skin.MEDIUM);
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            String line = lines.get(i);
            if (i == 2 && lines.size() > 3) line = line + "\u2026";
            skin.label(c, line, tx, t + 52 * dp + i * 18 * dp, 14f, 0xFFC3CEDE, Skin.MEDIUM, Paint.Align.LEFT);
        }
    }
}
