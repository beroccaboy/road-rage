package app.roadrage.core;

/** What happened when the player tapped the screen. */
public final class TapResult {
    public enum Kind { CAUGHT, NOT_CENTRED, WRONG_COLOUR, ALREADY_CAUGHT, MISSED, NOT_PLAYING }

    public final Kind kind;
    public final Track track;     // may be null
    public int points;
    public final CarColour colour; // colour of the car tapped, may be null
    public boolean golden;
    /** Bingo bonus included in points. */
    public int bingoBonus;
    public int bingoLines;
    public boolean bingoFull;
    /** The round had already run out when the tap landed, so a new colour was set first. */
    public boolean roundExpired;
    public final java.util.List<Badge> newBadges = new java.util.ArrayList<>();

    TapResult(Kind kind, Track track, int points, CarColour colour) {
        this.kind = kind; this.track = track; this.points = points; this.colour = colour;
    }
}
