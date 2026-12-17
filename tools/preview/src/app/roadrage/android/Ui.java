package app.roadrage.android;

/** Preview stand-in for Ui: only what the drawn views need, with no Android widgets. */
final class Ui {
    static int[] PREVIEW_INSETS = {0, 0, 0, 0};
    static boolean PREVIEW_CALM = false;
    static boolean reducedMotion(android.content.Context c) { return PREVIEW_CALM; }
    static int[] safeInsets(android.view.WindowInsets in) { return PREVIEW_INSETS.clone(); }
}
