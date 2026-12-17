package android.view;
import android.content.Context;
import android.graphics.Canvas;
public class View {
    private int w, h;
    private final Context ctx;
    public View(Context c) { ctx = c; }
    public Context getContext() { return ctx; }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public void setSizeForPreview(int w, int h) { int ow = this.w, oh = this.h; this.w = w; this.h = h; onSizeChanged(w, h, ow, oh); }
    protected void onSizeChanged(int w, int h, int ow, int oh) {}
    protected void onDraw(Canvas c) {}
    public void drawForPreview(Canvas c) { onDraw(c); }
    public boolean onTouchEvent(MotionEvent e) { return false; }
    public WindowInsets onApplyWindowInsets(WindowInsets in) { return in; }
    public void postInvalidateOnAnimation() {}
    public void invalidate() {}
    public void requestLayout() {}
    protected void onMeasure(int w, int h) {}
    protected final void setMeasuredDimension(int w, int h) { mw = w; mh = h; }
    private int mw, mh;
    public int measureForPreview(int w) { onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); return mh; }
    public static class MeasureSpec {
        public static final int UNSPECIFIED = 0, EXACTLY = 1 << 30, AT_MOST = 2 << 30;
        public static int makeMeasureSpec(int size, int mode) { return size | mode; }
        public static int getSize(int spec) { return spec & 0x3FFFFFFF; }
        public static int getMode(int spec) { return spec & 0xC0000000; }
    }
    public boolean performClick() { return true; }
    public void postInvalidate() {}
    public boolean performHapticFeedback(int k) { return true; }
    public void setContentDescription(CharSequence s) {}
    public void setFocusable(boolean b) {}
    public void setKeepScreenOn(boolean b) {}
    public void setSoundEffectsEnabled(boolean b) {}
    public boolean dispatchHoverEvent(MotionEvent e) { return false; }
}
