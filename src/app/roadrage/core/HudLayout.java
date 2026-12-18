package app.roadrage.core;

/** Where the target card goes in the top bar, kept clear of the score and garage pills. */
public final class HudLayout {
    private HudLayout() {}

    /**
     * Returns {centre x, width} for the target card. It is as wide as maxW allows within
     * the room between the pills (less a gap each side and room for the hurry shake), and
     * as near the screen's middle as it can be without touching either pill.
     */
    public static float[] targetCard(float scoreRight, float garageLeft, float screenMid,
                                     float maxW, float gap, float shake) {
        float room = garageLeft - scoreRight - 2 * gap - 2 * shake;
        float w = Math.min(maxW, Math.max(0f, room));
        float lo = scoreRight + gap + shake + w / 2f;
        float hi = garageLeft - gap - shake - w / 2f;
        float mid = lo > hi ? (scoreRight + garageLeft) / 2f : Math.max(lo, Math.min(hi, screenMid));
        return new float[] { mid, w };
    }
}
