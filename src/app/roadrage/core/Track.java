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

    /** The colour with the most votes so far, which steadies as more frames come in. */
    public CarColour colour() {
        int best = 0;
        for (int i = 1; i < colourVotes.length; i++) if (colourVotes[i] > colourVotes[best]) best = i;
        return CarColour.values()[best];
    }

    public boolean isConfirmed() { return confirmed; }
    public int getMissedFrames() { return missedFrames; }
}
