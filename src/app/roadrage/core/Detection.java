package app.roadrage.core;

/** One vehicle found in one frame. */
public final class Detection {
    public final Box box;
    public final float score;
    public final CarColour colour;

    public Detection(Box box, float score, CarColour colour) {
        this.box = box; this.score = score; this.colour = colour;
    }
}
