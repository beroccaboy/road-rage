package android.os;
public final class SystemClock {
    public static long NOW = 100_000L;
    public static long uptimeMillis() { return NOW; }
    public static long elapsedRealtime() { return NOW; }
}
