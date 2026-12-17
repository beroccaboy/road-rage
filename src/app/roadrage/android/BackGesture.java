package app.roadrage.android;

import android.app.Activity;
import android.os.Build;
import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Back button and back gesture for Android 16 and later.
 *
 * An app that targets Android 16 (API 36) no longer gets onBackPressed() there: the system asks
 * the window's OnBackInvokedDispatcher instead. The app is compiled against an older
 * android.jar, so the dispatcher is reached by reflection. On Android 15 and earlier nothing is
 * registered and onBackPressed() keeps working as before, so back is handled in exactly one place
 * on every version.
 */
final class BackGesture {
    private static final String TAG = "RoadRage";
    private static final int API_36 = 36;

    private final Object dispatcher;
    private final Object callback;

    private BackGesture(Object dispatcher, Object callback) {
        this.dispatcher = dispatcher;
        this.callback = callback;
    }

    /** Sends back presses to onBack on Android 16+. Returns null where nothing is needed or it fails. */
    static BackGesture register(Activity activity, final Runnable onBack) {
        if (Build.VERSION.SDK_INT < API_36) return null;
        try {
            Object dispatcher = Activity.class.getMethod("getOnBackInvokedDispatcher").invoke(activity);
            Class<?> callbackType = Class.forName("android.window.OnBackInvokedCallback");
            Object callback = Proxy.newProxyInstance(callbackType.getClassLoader(), new Class<?>[] {callbackType},
                    new InvocationHandler() {
                        @Override public Object invoke(Object proxy, Method method, Object[] args) {
                            String name = method.getName();
                            if (name.equals("onBackInvoked")) { onBack.run(); return null; }
                            if (name.equals("equals")) return proxy == args[0];
                            if (name.equals("hashCode")) return System.identityHashCode(proxy);
                            if (name.equals("toString")) return "RoadRageBack";
                            return null; // other default methods (progress, cancel) need nothing
                        }
                    });
            Class<?> dispatcherType = Class.forName("android.window.OnBackInvokedDispatcher");
            dispatcherType.getMethod("registerOnBackInvokedCallback", int.class, callbackType)
                    .invoke(dispatcher, 0 /* PRIORITY_DEFAULT */, callback);
            return new BackGesture(dispatcher, callback);
        } catch (Throwable t) {
            Log.w(TAG, "Back gesture callback not registered", t);
            return null;
        }
    }

    void unregister() {
        try {
            Class<?> callbackType = Class.forName("android.window.OnBackInvokedCallback");
            Class.forName("android.window.OnBackInvokedDispatcher")
                    .getMethod("unregisterOnBackInvokedCallback", callbackType)
                    .invoke(dispatcher, callback);
        } catch (Throwable t) {
            Log.w(TAG, "Back gesture callback not unregistered", t);
        }
    }
}
