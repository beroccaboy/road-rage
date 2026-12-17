package app.roadrage.android;

import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * Makes the buttons and labels drawn on one canvas visible to TalkBack and other screen readers,
 * as separate items with their own place on screen, label and tap action (RR-012).
 * A view lists its items on every draw with begin, add and end.
 */
final class A11y {
    private static final class Item {
        int id;
        final RectF bounds = new RectF();
        String label;
        Runnable click;
    }

    private final View host;
    private final List<Item> items = new ArrayList<>();
    private final List<Item> next = new ArrayList<>();
    private int focused = Integer.MIN_VALUE, hovered = Integer.MIN_VALUE;
    private String signature = "";

    A11y(View host) {
        this.host = host;
        host.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        host.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public AccessibilityNodeProvider getAccessibilityNodeProvider(View v) { return provider; }
        });
    }

    private boolean on() {
        AccessibilityManager m = (AccessibilityManager) host.getContext().getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
        return m != null && m.isEnabled();
    }

    void begin() { next.clear(); }

    /** An item on screen. click null means it is read out but has no action. */
    void add(int id, RectF bounds, String label, Runnable click) {
        Item it = new Item();
        it.id = id;
        it.bounds.set(bounds);
        it.label = label;
        it.click = click;
        next.add(it);
    }

    /** Tells the screen reader when the items or their words change. */
    void end() {
        StringBuilder sig = new StringBuilder();
        for (Item it : next) sig.append(it.id).append(':').append(it.label).append('|');
        items.clear();
        items.addAll(next);
        String s = sig.toString();
        if (!s.equals(signature)) {
            signature = s;
            if (on()) host.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        }
    }

    private Item find(int id) {
        for (Item it : items) if (it.id == id) return it;
        return null;
    }

    /** Explore by touch: says the item under the finger. */
    boolean onHover(MotionEvent e) {
        if (!on()) return false;
        int id = Integer.MIN_VALUE;
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).bounds.contains(e.getX(), e.getY())) { id = items.get(i).id; break; }
        }
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_HOVER_EXIT) id = Integer.MIN_VALUE;
        if (id != hovered) {
            if (id != Integer.MIN_VALUE) send(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
            if (hovered != Integer.MIN_VALUE) send(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
            hovered = id;
        }
        return id != Integer.MIN_VALUE;
    }

    private void send(int id, int type) {
        ViewParent parent = host.getParent();
        Item it = find(id);
        if (parent == null || it == null || !on()) return;
        AccessibilityEvent ev = AccessibilityEvent.obtain(type);
        ev.setPackageName(host.getContext().getPackageName());
        ev.setClassName(it.click != null ? "android.widget.Button" : "android.widget.TextView");
        ev.setSource(host, id);
        ev.getText().add(it.label);
        ev.setContentDescription(it.label);
        ev.setEnabled(true);
        parent.requestSendAccessibilityEvent(host, ev);
    }

    private final AccessibilityNodeProvider provider = new AccessibilityNodeProvider() {
        @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
            if (id == View.NO_ID) {
                AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(host);
                host.onInitializeAccessibilityNodeInfo(info);
                for (Item it : items) info.addChild(host, it.id);
                return info;
            }
            Item it = find(id);
            if (it == null) return null;
            AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(host, id);
            info.setPackageName(host.getContext().getPackageName());
            info.setClassName(it.click != null ? "android.widget.Button" : "android.widget.TextView");
            info.setParent(host);
            info.setContentDescription(it.label);
            info.setText(it.label);
            Rect r = new Rect();
            it.bounds.round(r);
            info.setBoundsInParent(r);
            int[] loc = new int[2];
            host.getLocationOnScreen(loc);
            r.offset(loc[0], loc[1]);
            info.setBoundsInScreen(r);
            info.setVisibleToUser(true);
            info.setEnabled(true);
            info.setFocusable(true);
            if (it.click != null) {
                info.setClickable(true);
                info.addAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            info.setAccessibilityFocused(focused == id);
            info.addAction(focused == id ? AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                    : AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
            return info;
        }

        @Override public boolean performAction(int id, int action, Bundle args) {
            if (id == View.NO_ID) return host.performAccessibilityAction(action, args);
            Item it = find(id);
            if (it == null) return false;
            switch (action) {
                case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS:
                    if (focused == id) return false;
                    focused = id;
                    host.invalidate();
                    send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
                    return true;
                case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:
                    if (focused != id) return false;
                    focused = Integer.MIN_VALUE;
                    host.invalidate();
                    send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
                    return true;
                case AccessibilityNodeInfo.ACTION_CLICK:
                    if (it.click == null) return false;
                    send(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
                    it.click.run();
                    return true;
                default:
                    return false;
            }
        }
    };
}
