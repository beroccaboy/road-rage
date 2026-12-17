package app.roadrage.core;

/**
 * Points per colour. Starts from how rare each colour usually is, then adjusts to what the
 * camera actually sees on this trip: a colour that turns out common is worth less.
 */
public final class ScoreTable {
    private static final float SMOOTHING_SIGHTINGS = 10f;
    private final int[] seen = new int[CarColour.values().length];
    private int total;

    public void addSighting(CarColour c) { seen[c.ordinal()]++; total++; }

    public int sightings(CarColour c) { return seen[c.ordinal()]; }
    public int totalSightings() { return total; }

    /** The share of cars this colour would have if the base points were exactly right. */
    static float expectedShare(CarColour c) {
        float sum = 0f;
        for (CarColour x : CarColour.values()) sum += 1f / x.basePoints;
        return (1f / c.basePoints) / sum;
    }

    public int points(CarColour c) {
        float expected = expectedShare(c);
        float observed = (seen[c.ordinal()] + SMOOTHING_SIGHTINGS * expected) / (total + SMOOTHING_SIGHTINGS);
        double p = c.basePoints * Math.sqrt(expected / observed);
        long rounded = Math.round(p);
        return (int) Math.max(1, Math.min(30, rounded));
    }
}
