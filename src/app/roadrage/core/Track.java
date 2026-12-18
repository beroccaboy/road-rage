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
    /** Votes for "could also be this pale colour", from frames in hard sun. */
    final float[] alsoVotes = new float[CarColour.values().length];
    /** A pale car counts for the other pale colour too once this share of its votes says it could be. */
    static final float ALSO_PALE_TRACK_SHARE = 0.40f;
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
        if (d.alsoPale != null) alsoVotes[d.alsoPale.ordinal()] += d.score;
    }

    /**
     * True when this car can be caught for the target colour: its own colour, or, for a pale car
     * in hard sun where silver and white look alike, the other pale colour once enough frames said so.
     */
    public boolean matches(CarColour target) {
        CarColour c = colour();
        if (c == target) return true;
        if (!isPale(c) || !isPale(target)) return false;
        float own = colourVotes[c.ordinal()];
        return own > 0f && alsoVotes[target.ordinal()] + colourVotes[target.ordinal()] >= ALSO_PALE_TRACK_SHARE * own;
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
