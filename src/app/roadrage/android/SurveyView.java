package app.roadrage.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.roadrage.core.CarColour;
import app.roadrage.core.Detection;
import app.roadrage.core.SurveyLabel;

/**
 * The survey's screen: the game's colour read over each car, live or on a frozen frame.
 * Tap a car on the live picture to check it: the picture freezes on that car, the app says
 * what colour it thinks, and the tester taps Right or the real colour. Then it's back to the
 * camera. Tapping away from a car freezes the picture to label several cars in it.
 */
final class SurveyView extends View {
    interface Listener {
        void onFreeze();
        void onUnfreeze();
        void onLabel(SurveyActivity.Frame f, Detection d, SurveyLabel label, String otherName, String via);
        void onOther(SurveyActivity.Frame f, Detection d, String via);
        void onSend();
        void onClearAsked();
        void onWeather();
    }

    private static final SurveyLabel[] COLOURS = SurveyLabel.values();
    private final Listener listener;
    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int imageW = 16, imageH = 9;
    private float offX, offY, dispW, dispH;
    private SurveyActivity.Frame live, frozen;
    private Bitmap frozenBitmap;
    private Detection selected;
    private final Map<Detection, SurveyLabel> labelled = new HashMap<>();
    private int saved, right, wrong;
    /** True when the picture was frozen by tapping a car: back to the camera once it's labelled. */
    private boolean shot;
    /** A blind shot hides the app's read until the tester has picked (RR-028): every BLIND_EVERY-th car tapped. */
    private static final int BLIND_EVERY = 8;
    private boolean blind;
    private int shots;
    /** The car whose answer is being saved: no more answers for it until the save lands or fails (RR-029). */
    private Detection pending;
    private String flash;
    private long flashUntil;
    private String weather = "";
    private final RectF sendBtn = new RectF(), clearBtn = new RectF(), backBtn = new RectF(), rightBtn = new RectF(),
            silverBtn = new RectF(), weatherBtn = new RectF();
    private final RectF[] swatches = new RectF[COLOURS.length + 1];

    SurveyView(Context c, Listener listener) {
        super(c);
        this.listener = listener;
        dp = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < swatches.length; i++) swatches[i] = new RectF();
    }

    void setImageSize(int w, int h) { imageW = Math.max(1, w); imageH = Math.max(1, h); layout(); invalidate(); }

    float[] displayRect() { return new float[]{offX, offY, dispW, dispH}; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { layout(); }

    private void layout() {
        float vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0) return;
        float scale = Math.max(vw / imageW, vh / imageH);
        dispW = imageW * scale;
        dispH = imageH * scale;
        offX = (vw - dispW) / 2f;
        offY = (vh - dispH) / 2f;
    }

    void setWeather(String label) { weather = label == null ? "" : label; invalidate(); }

    void setSaved(int n, int[] tally) {
        saved = n;
        if (tally != null) { right = tally[0]; wrong = tally[1]; }
        invalidate();
    }

    void setLive(SurveyActivity.Frame f) { live = f; invalidate(); }

    SurveyActivity.Frame live() { return live; }

    void freeze(SurveyActivity.Frame f) {
        frozen = f;
        selected = null;
        pending = null;
        blind = false;
        labelled.clear();
        if (frozenBitmap != null) frozenBitmap.recycle();
        frozenBitmap = Bitmap.createBitmap(f.argb, f.width, f.height, Bitmap.Config.ARGB_8888);
        invalidate();
    }

    void unfreeze() {
        frozen = null;
        shot = false;
        blind = false;
        pending = null;
        selected = null;
        labelled.clear();
        if (frozenBitmap != null) { frozenBitmap.recycle(); frozenBitmap = null; }
        invalidate();
    }

    /** An answer for this car is on its way to storage. */
    void setPending(SurveyActivity.Frame f, Detection d) { if (f == frozen) { pending = d; invalidate(); } }

    /** The save failed: the car can be answered again. */
    void saveFailed(SurveyActivity.Frame f, Detection d) { if (f == frozen && pending == d) { pending = null; invalidate(); } }

    void markLabelled(SurveyActivity.Frame f, Detection d, SurveyLabel label) {
        if (f != frozen) return; // saved after the tester moved on: nothing to mark on screen
        labelled.put(d, label);
        if (pending == d) pending = null;
        if (selected == d) selected = null; // multi-car mode: keep a newer selection (RR-029)
        if (shot) {
            String app = d.colour.label;
            flash = label == null ? "Saved, unscored (app said " + app + ")"
                    : label.game == d.colour ? "\u2713 Right: " + label.label
                    : label == SurveyLabel.OTHER ? "Saved as Other (app said " + app + ")"
                    : "\u2717 App said " + app + ", really " + label.label;
            flashUntil = System.currentTimeMillis() + 1500;
            listener.onUnfreeze();
            postInvalidateDelayed(1600);
        }
        invalidate();
    }

    /** The car under a point on screen: the smallest, which is usually the nearer one in front. */
    private Detection carAt(SurveyActivity.Frame f, float x, float y) {
        if (f == null) return null;
        Detection hit = null;
        float best = Float.MAX_VALUE;
        for (Detection d : f.found) {
            RectF r = toScreen(d);
            r.inset(-8 * dp, -8 * dp);
            if (r.contains(x, y) && d.box.area() < best) { hit = d; best = d.box.area(); }
        }
        return hit;
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        SurveyActivity.Frame f = frozen != null ? frozen : live;
        if (frozen != null && frozenBitmap != null) {
            c.drawColor(0xFF000000);
            c.drawBitmap(frozenBitmap, null, new RectF(offX, offY, offX + dispW, offY + dispH), null);
        }
        if (f != null) {
            for (Detection d : f.found) drawCar(c, d);
        }
        // Top bar.
        fill.setColor(0xCC0B1220);
        c.drawRect(0, 0, w, 52 * dp, fill);
        String title = "Survey \u00B7 " + saved + (saved == 1 ? " car" : " cars");
        if (right + wrong > 0) title += " \u00B7 right " + right + " / wrong " + wrong + " (" + Math.round(100f * right / (right + wrong)) + "%)";
        label(c, title, 16 * dp, 33 * dp, 16, 0xFFFFFFFF, Paint.Align.LEFT, true);
        button(c, sendBtn, w - 128 * dp, 8 * dp, 112 * dp, 36 * dp, "Send data", 0xFFFFD320, 0xFF0B1220);
        button(c, clearBtn, w - 248 * dp, 8 * dp, 112 * dp, 36 * dp, "Delete all", 0xFF2A3B55, 0xFFFFFFFF);
        boolean noWeather = weather.isEmpty();
        button(c, weatherBtn, w - 408 * dp, 8 * dp, 152 * dp, 36 * dp, noWeather ? "Set weather" : weather,
                noWeather ? 0xFFFF8A1F : 0xFF2A3B55, 0xFFFFFFFF);
        if (frozen != null && !shot) {
            button(c, backBtn, 16 * dp, 62 * dp, 170 * dp, 40 * dp, "Back to camera", 0xFF2EC4F0, 0xFF0B1220);
        } else {
            backBtn.setEmpty();
        }
        // Bottom: a hint, or the colours to pick from.
        if (frozen != null && selected != null) {
            drawPalette(c, w, h);
        } else {
            for (RectF r : swatches) r.setEmpty();
            rightBtn.setEmpty();
            boolean flashing = frozen == null && flash != null && System.currentTimeMillis() < flashUntil;
            String hint = flashing ? flash
                    : frozen == null ? "Tap a car to check its colour"
                    : frozen.found.isEmpty() ? "No cars found in this picture. Tap Back to camera."
                    : "Tap a car, then say if the app is right. Tap it again to change it.";
            fill.setColor(0xCC0B1220);
            text.setTextSize(18 * dp);
            float tw = text.measureText(hint) + 40 * dp;
            c.drawRoundRect(new RectF((w - tw) / 2, h - 60 * dp, (w + tw) / 2, h - 14 * dp), 14 * dp, 14 * dp, fill);
            label(c, hint, w / 2, h - 30 * dp, 18, 0xFFFFFFFF, Paint.Align.CENTER, true);
        }
    }

    private void drawCar(Canvas c, Detection d) {
        RectF r = toScreen(d);
        boolean isDone = labelled.containsKey(d);
        SurveyLabel done = labelled.get(d);
        boolean sel = d == selected;
        line.setStrokeWidth((sel ? 5 : 3) * dp);
        line.setColor(sel ? 0xFFFFD320 : isDone ? 0xFF2E9E4A : 0xFFFFFFFF);
        c.drawRoundRect(r, 8 * dp, 8 * dp, line);
        // The app's read is written over cars only when labelling several in a frozen picture.
        // On the live picture and a tapped car it shows in the question, or not at all for a
        // blind shot, so the tester isn't led by it (RR-028).
        if (frozen == null || shot) return;
        StringBuilder s = new StringBuilder(d.colour.label);
        for (CarColour a : d.also) s.append("/").append(a.label);
        if (isDone) s.insert(0, "\u2713 " + (done == null ? "Not sure" : done.label) + "  (app: ").append(")");
        else if (frozen != null) s.insert(0, "app: ");
        text.setTextSize(15 * dp);
        float tw = text.measureText(s.toString()) + 16 * dp;
        fill.setColor(0xDD0B1220);
        float top = Math.max(0, r.top - 26 * dp);
        c.drawRoundRect(new RectF(r.left, top, r.left + tw, top + 24 * dp), 6 * dp, 6 * dp, fill);
        label(c, s.toString(), r.left + 8 * dp, top + 17 * dp, 15, 0xFFFFFFFF, Paint.Align.LEFT, true);
    }

    private void drawPalette(Canvas c, float w, float h) {
        int n = swatches.length;
        float gap = 6 * dp, side = 12 * dp;
        float bw = (w - 2 * side - gap * (n - 1)) / n, bh = 56 * dp, y = h - bh - 12 * dp;
        float rowTop = y - 30 * dp, rightH = 56 * dp, rightTop = rowTop - rightH - 12 * dp;
        fill.setColor(0xE60B1220);
        c.drawRect(0, rightTop - 44 * dp, w, h, fill);
        boolean busy = pending != null;
        if (blind) {
            rightBtn.setEmpty();
            silverBtn.setEmpty();
            label(c, "What colour is it? (the app's guess shows after)", side, rightTop + rightH - 8 * dp, 18, 0xFFFFFFFF, Paint.Align.LEFT, true);
            label(c, busy ? "Saving\u2026" : "Tap its real colour:", side, y - 10 * dp, 15, 0xFFCCD6E4, Paint.Align.LEFT, false);
        } else {
            // Ask about the app's main read only; alternates aren't offered as "right" (RR-028).
            label(c, "I think it's " + selected.colour.label + ".", side, rightTop - 14 * dp, 18, 0xFFFFFFFF, Paint.Align.LEFT, true);
            float rw = Math.min((w - 2 * side - gap) / 2, 260 * dp);
            int yes = busy ? 0xFF4A5A70 : 0xFF2E9E4A;
            button(c, rightBtn, side, rightTop, rw, rightH, "\u2713 Yes, " + selected.colour.label, yes, 0xFFFFFFFF);
            if (selected.colour == CarColour.GREY) {
                button(c, silverBtn, side + rw + gap * 2, rightTop, rw, rightH, "\u2713 Yes, Silver", yes, 0xFFFFFFFF);
            } else {
                silverBtn.setEmpty();
            }
            label(c, busy ? "Saving\u2026" : "No? Tap its real colour:", side, y - 10 * dp, 15, 0xFFCCD6E4, Paint.Align.LEFT, false);
        }
        for (int i = 0; i < n; i++) {
            float x = side + i * (bw + gap);
            swatches[i].set(x, y, x + bw, y + bh);
            if (i < COLOURS.length) {
                SurveyLabel col = COLOURS[i];
                fill.setColor(col.argb);
                c.drawRoundRect(swatches[i], 10 * dp, 10 * dp, fill);
                line.setStrokeWidth(2 * dp);
                line.setColor(0xFFFFFFFF);
                c.drawRoundRect(swatches[i], 10 * dp, 10 * dp, line);
                String name = col == SurveyLabel.OTHER ? "Other\u2026" : col.label;
                label(c, name, swatches[i].centerX(), swatches[i].centerY() + 6 * dp, 13, col.isLight() ? 0xFF0B1220 : 0xFFFFFFFF, Paint.Align.CENTER, true);
            } else {
                fill.setColor(0xFF2A3B55);
                c.drawRoundRect(swatches[i], 10 * dp, 10 * dp, fill);
                label(c, "Not sure", swatches[i].centerX(), swatches[i].centerY() + 6 * dp, 13, 0xFFFFFFFF, Paint.Align.CENTER, true);
            }
        }
    }

    private RectF toScreen(Detection d) {
        return new RectF(offX + d.box.left * dispW, offY + d.box.top * dispH, offX + d.box.right * dispW, offY + d.box.bottom * dispH);
    }

    private void button(Canvas c, RectF out, float x, float y, float bw, float bh, String s, int bg, int fg) {
        out.set(x, y, x + bw, y + bh);
        fill.setColor(bg);
        c.drawRoundRect(out, 12 * dp, 12 * dp, fill);
        label(c, s, out.centerX(), out.centerY() + 6 * dp, 16, fg, Paint.Align.CENTER, true);
    }

    private void label(Canvas c, String s, float x, float y, float sp, int colour, Paint.Align align, boolean bold) {
        text.setTextSize(sp * dp);
        text.setColor(colour);
        text.setTextAlign(align);
        text.setFakeBoldText(bold);
        c.drawText(s, x, y, text);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
        float x = e.getX(), y = e.getY();
        if (sendBtn.contains(x, y)) { listener.onSend(); return true; }
        if (clearBtn.contains(x, y)) { listener.onClearAsked(); return true; }
        if (weatherBtn.contains(x, y)) { listener.onWeather(); return true; }
        if (frozen == null) {
            if (y <= 52 * dp) return true;
            Detection hit = carAt(live, x, y);
            listener.onFreeze();
            if (frozen != null && hit != null && frozen.found.contains(hit)) {
                selected = hit;
                shot = true;
                blind = ++shots % BLIND_EVERY == 0;
            }
            invalidate();
            return true;
        }
        if (backBtn.contains(x, y)) { listener.onUnfreeze(); return true; }
        if (selected != null) {
            boolean onPanel = rightBtn.contains(x, y) || silverBtn.contains(x, y);
            for (RectF r : swatches) onPanel |= r.contains(x, y);
            if (onPanel && pending != null) return true; // still saving this car's answer (RR-029)
            if (rightBtn.contains(x, y)) {
                SurveyLabel as = SurveyLabel.of(selected.colour);
                if (as != null) listener.onLabel(frozen, selected, as, "", "right");
                return true;
            }
            if (silverBtn.contains(x, y)) {
                listener.onLabel(frozen, selected, SurveyLabel.SILVER, "", "right");
                return true;
            }
            String via = blind ? "blind" : "pick";
            for (int i = 0; i < swatches.length; i++) {
                if (swatches[i].contains(x, y)) {
                    SurveyLabel l = i < COLOURS.length ? COLOURS[i] : null;
                    if (l == SurveyLabel.OTHER) listener.onOther(frozen, selected, via);
                    else listener.onLabel(frozen, selected, l, "", via);
                    return true;
                }
            }
        }
        if (pending != null) return true;
        Detection hit = carAt(frozen, x, y);
        if (hit == null && shot) { listener.onUnfreeze(); return true; } // tapped away: back to the camera
        selected = hit;
        invalidate();
        return true;
    }
}
