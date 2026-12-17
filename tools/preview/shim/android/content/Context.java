package android.content;
import android.content.res.Resources;
public class Context {
    public static float DENSITY = 2.75f;
    private final Resources r = new Resources();
    public Resources getResources() { return r; }
}
