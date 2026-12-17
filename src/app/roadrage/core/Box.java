package app.roadrage.core;

/** An axis-aligned box in normalised 0..1 image coordinates. */
public final class Box {
    public float left, top, right, bottom;

    public Box(float left, float top, float right, float bottom) {
        this.left = left; this.top = top; this.right = right; this.bottom = bottom;
    }

    public float width() { return right - left; }
    public float height() { return bottom - top; }
    public float area() { return Math.max(0f, width()) * Math.max(0f, height()); }
    public float centerX() { return (left + right) / 2f; }
    public float centerY() { return (top + bottom) / 2f; }

    public boolean contains(float x, float y) {
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    /** True when the point is within the inner part of the box (fraction 0..1 of the half sizes). */
    public boolean containsInner(float x, float y, float fraction) {
        return Math.abs(x - centerX()) <= width() / 2f * fraction
                && Math.abs(y - centerY()) <= height() / 2f * fraction;
    }

    public static float iou(Box a, Box b) {
        float l = Math.max(a.left, b.left), t = Math.max(a.top, b.top);
        float r = Math.min(a.right, b.right), bt = Math.min(a.bottom, b.bottom);
        float inter = Math.max(0f, r - l) * Math.max(0f, bt - t);
        float union = a.area() + b.area() - inter;
        return union <= 0f ? 0f : inter / union;
    }

    /**
     * This box grown around its centre so it is at least minW wide and minH high, for a fair
     * touch target on a small or distant car. A box already big enough comes back unchanged.
     */
    public Box atLeast(float minW, float minH) {
        float w = Math.max(width(), minW), h = Math.max(height(), minH);
        float cx = centerX(), cy = centerY();
        return new Box(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    }

    public Box copy() { return new Box(left, top, right, bottom); }
}
