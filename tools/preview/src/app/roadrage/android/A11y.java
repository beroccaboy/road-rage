package app.roadrage.android;

/** Preview stand-in for A11y: records nothing, as there's no screen reader on a desktop JVM. */
final class A11y {
    A11y(android.view.View host) {}
    void begin() {}
    void add(int id, android.graphics.RectF bounds, String label, Runnable click) {}
    void end() {}
    boolean onHover(android.view.MotionEvent e) { return false; }
}
