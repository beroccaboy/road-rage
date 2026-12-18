package app.roadrage.core;

/** One vehicle found in one frame. */
public final class Detection {
    public final Box box;
    public final float score;
    public final CarColour colour;
    /** The other pale colour this car could be, in hard sun when the game isn't sure; else null. */
    public final CarColour alsoPale;

    public Detection(Box box, float score, CarColour colour) { this(box, score, colour, null); }

    public Detection(Box box, float score, CarColour colour, CarColour alsoPale) {
        this.box = box; this.score = score; this.colour = colour; this.alsoPale = alsoPale;
    }
}
