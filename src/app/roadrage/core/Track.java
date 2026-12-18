package app.roadrage.core;

/**
 * One vehicle followed across frames by where it is on screen. Nothing that identifies
 * the vehicle (no number plate, no picture) is kept: only its box and colour votes.
 */
public final class Track {
    public final int id;
    public final Box box;
    public final long firstSeenMs;
    final float[] colourVotes = new float[CarColour.values().length];
    /**
     * For each colour, the share of recent frames that said this car could also be it (a running
     * average). Only hard-sun frames ever say so, so it is zero under cloud and fades within a few
     * frames when the light changes (RR-020).
     */
    final float[] alsoShare = new float[CarColour.values().length];
    /** How fast alsoShare follows new frames: each frame moves it this far towards 0 or 1. */
    static final float ALSO_RATE = 0.25f;
    /** The car counts for another colour while at least this share of recent frames says it could be. */
    static final float ALSO_TRACK_SHARE = 0.40f;
    int framesSeen;
    int missedFrames;
    boolean confirmed;
    public boolean caught;
    /** A golden car can be caught whatever the target colour, for a big bonus. */
    public boolean golden;
    /** When it was caught, for the capture animation. */
    public long caughtAtMs;

    Track(int id, Box box, long now) {
        this.id = id;
        this.box = box.copy();
        this.firstSeenMs = now;
    }

    void vote(CarColour c, float weight) { colourVotes[c.ordinal()] += weight; }

    void vote(Detection d) {
        vote(d.colour, d.score);
        for (int i = 0; i < alsoShare.length; i++) {
            boolean said = false;
            for (CarColour a : d.also) if (a.ordinal() == i) said = true;
            alsoShare[i] += ((said ? 1f : 0f) - alsoShare[i]) * ALSO_RATE;
        }
    }

    /**
     * True when this car can be caught for the target colour. Its own colour always counts.
     * Another colour counts only for a pale car with recent hard-sun evidence that it could be
     * that colour: the other pale colour (silver and white look alike in sun), or Blue where
     * blue sky tint was corrected away. Ordinary mixed votes never make a car match twice (RR-020).
     */
    public boolean matches(CarColour target) {
        CarColour c = colour();
        if (c == target) return true;
        if (target == null || !isPale(c)) return false;
        if (!isPale(target) && target != CarColour.BLUE) return false;
        return alsoShare[target.ordinal()] >= ALSO_TRACK_SHARE;
    }

    static boolean isPale(CarColour c) { return c == CarColour.WHITE || c == CarColour.GREY; }

    /** The colour with the most votes so far, which steadies as more frames come in. */
    public CarColour colour() {
        int best = 0;
        for (int i = 1; i < colourVotes.length; i++) if (colourVotes[i] > colourVotes[best]) best = i;
        return CarColour.values()[best];
    }

    public boolean isConfirmed() { return confirmed; }
    public int getMissedFrames() { return missedFrames; }
}
