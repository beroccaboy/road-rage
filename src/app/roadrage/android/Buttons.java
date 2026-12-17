package app.roadrage.android;

import android.graphics.RectF;
import android.view.MotionEvent;

/** Tap handling for buttons drawn on a canvas: press shows, release on the same button clicks. */
final class Buttons {
    private final RectF[] hits;
    private int pressed = -1;

    Buttons(int count) {
        hits = new RectF[count];
        for (int i = 0; i < count; i++) hits[i] = new RectF();
    }

    /** Where button i is on screen, after any scaling, with a little slop round it for small fingers. */
    void place(int i, RectF onScreen, float slop) {
        hits[i].set(onScreen.left - slop, onScreen.top - slop, onScreen.right + slop, onScreen.bottom + slop);
    }

    void hide(int i) { hits[i].setEmpty(); }

    boolean isPressed(int i) { return pressed == i; }

    private int find(float x, float y) {
        for (int i = 0; i < hits.length; i++) if (hits[i].contains(x, y)) return i;
        return -1;
    }

    /** Returns the button clicked by this event, or -1. */
    int onTouch(MotionEvent e) {
        int hit = find(e.getX(), e.getY());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: pressed = hit; return -1;
            case MotionEvent.ACTION_MOVE: if (hit != pressed) pressed = -1; return -1;
            case MotionEvent.ACTION_UP: {
                int clicked = hit >= 0 && hit == pressed ? hit : -1;
                pressed = -1;
                return clicked;
            }
            default: pressed = -1; return -1;
        }
    }
}
