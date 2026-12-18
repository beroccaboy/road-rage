package app.roadrage.core;

/** One vehicle found in one frame. */
public final class Detection {
    public final Box box;
    public final float score;
    public final CarColour colour;
    /** Other colours this car could be in this frame, in hard sun when the game isn't sure; usually empty. */
    public final CarColour[] also;
    /** The detector's own confidence, before the colour read adjusted it into score; -1 if not known. */
    public final float detScore;

    public Detection(Box box, float score, CarColour colour) { this(box, score, colour, ColourClassifier.NONE); }

    public Detection(Box box, float score, CarColour colour, CarColour... also) {
        this(box, score, -1f, colour, also);
    }

    public Detection(Box box, float score, float detScore, CarColour colour, CarColour[] also) {
        this.box = box; this.score = score; this.detScore = detScore; this.colour = colour;
        this.also = also == null ? ColourClassifier.NONE : also;
    }
}
