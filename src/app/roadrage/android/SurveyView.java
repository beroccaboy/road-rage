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
 * The survey's screen: the game's colour read over each car, live or on a frozen frame,
 * and a row of colours to say what a car really is.
 */
final class SurveyView extends View {
    interface Listener {
        void onFreeze();
        void onUnfreeze();
        void onLabel(SurveyActivity.Frame f, Detection d, SurveyLabel label);
        void onSend();
        void onClearAsked();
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
    private int saved;
    private final RectF sendBtn = new RectF(), clearBtn = new RectF(), backBtn = new RectF();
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

    void setSaved(int n) { saved = n; invalidate(); }

    void setLive(SurveyActivity.Frame f) { live = f; invalidate(); }

    SurveyActivity.Frame live() { return live; }

    void freeze(SurveyActivity.Frame f) {
        frozen = f;
        selected = null;
        labelled.clear();
        if (frozenBitmap != null) frozenBitmap.recycle();
        frozenBitmap = Bitmap.createBitmap(f.argb, f.width, f.height, Bitmap.Config.ARGB_8888);
        invalidate();
    }

    void unfreeze() {
        frozen = null;
        selected = null;
        labelled.clear();
        if (frozenBitmap != null) { frozenBitmap.recycle(); frozenBitmap = null; }
        invalidate();
    }

    void markLabelled(SurveyActivity.Frame f, Detection d, SurveyLabel label) {
        if (f != frozen) return; // saved after the tester moved on: nothing to mark on screen
        labelled.put(d, label);
        selected = null;
        invalidate();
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
        String title = "Colour survey  \u00B7  " + saved + (saved == 1 ? " car saved" : " cars saved");
        if (f != null && f.light != null) {
            title += String.format(java.util.Locale.ROOT, "  \u00B7  light %.2f, contrast %.2f%s",
                    f.light.level, f.light.contrast, f.light.sunny ? " (sun)" : "");
        }
        label(c, title, 16 * dp, 33 * dp, 16, 0xFFFFFFFF, Paint.Align.LEFT, true);
        button(c, sendBtn, w - 140 * dp, 8 * dp, 124 * dp, 36 * dp, "Send data", 0xFFFFD320, 0xFF0B1220);
        button(c, clearBtn, w - 280 * dp, 8 * dp, 124 * dp, 36 * dp, "Delete all", 0xFF2A3B55, 0xFFFFFFFF);
        if (frozen != null) {
            button(c, backBtn, 16 * dp, 62 * dp, 170 * dp, 40 * dp, "Back to camera", 0xFF2EC4F0, 0xFF0B1220);
        } else {
            backBtn.setEmpty();
        }
        // Bottom: a hint, or the colours to pick from.
        if (frozen != null && selected != null) {
            drawPalette(c, w, h);
        } else {
            for (RectF r : swatches) r.setEmpty();
            String hint = frozen == null ? "Tap anywhere to freeze the picture"
                    : frozen.found.isEmpty() ? "No cars found in this picture. Tap Back to camera."
                    : "Tap a car, then pick its real colour. Tap it again to change it.";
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
        float bw = (w - 2 * side - gap * (n - 1)) / n, bh = 64 * dp, y = h - bh - 12 * dp;
        fill.setColor(0xDD0B1220);
        c.drawRect(0, y - 40 * dp, w, h, fill);
        label(c, "What colour is it really?", side, y - 14 * dp, 16, 0xFFFFFFFF, Paint.Align.LEFT, true);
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
                label(c, col.label, swatches[i].centerX(), swatches[i].centerY() + 6 * dp, 13, col.isLight() ? 0xFF0B1220 : 0xFFFFFFFF, Paint.Align.CENTER, true);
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
        if (frozen == null) { if (y > 52 * dp) listener.onFreeze(); return true; }
        if (backBtn.contains(x, y)) { listener.onUnfreeze(); return true; }
        if (selected != null) {
            for (int i = 0; i < swatches.length; i++) {
                if (swatches[i].contains(x, y)) {
                    listener.onLabel(frozen, selected, i < COLOURS.length ? COLOURS[i] : null);
                    return true;
                }
            }
        }
        // Pick the smallest car under the finger: usually the nearer one in front.
        Detection hit = null;
        float best = Float.MAX_VALUE;
        for (Detection d : frozen.found) {
            RectF r = toScreen(d);
            r.inset(-8 * dp, -8 * dp);
            if (r.contains(x, y) && d.box.area() < best) { hit = d; best = d.box.area(); }
        }
        selected = hit;
        invalidate();
        return true;
    }
}
