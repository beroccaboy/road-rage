package app.roadrage.core;

/**
 * What the tester says a car really is, in the colour survey. The game's colours plus Silver,
 * which the game folds into Grey: the survey keeps it apart so White, Silver and Grey can be
 * told apart in the data (RR-024). Not sure is a null label.
 */
public enum SurveyLabel {
    WHITE("White", 0xFFF4F4F4, CarColour.WHITE),
    SILVER("Silver", 0xFFC9CDD3, CarColour.GREY),
    GREY("Grey", 0xFF9A9EA6, CarColour.GREY),
    BLACK("Black", 0xFF1E1E1E, CarColour.BLACK),
    RED("Red", 0xFFD7263D, CarColour.RED),
    BLUE("Blue", 0xFF1F5FD6, CarColour.BLUE),
    BROWN("Brown", 0xFF8A5A33, CarColour.BROWN),
    GREEN("Green", 0xFF2E9E4A, CarColour.GREEN),
    ORANGE("Orange", 0xFFFF8A1F, CarColour.ORANGE),
    YELLOW("Yellow", 0xFFFFD320, CarColour.YELLOW),
    PURPLE("Purple", 0xFF8E44D1, CarColour.PURPLE);

    public final String label;
    public final int argb;
    /** The game colour this counts as when scoring the game: Silver plays as Grey. */
    public final CarColour game;

    SurveyLabel(String label, int argb, CarColour game) {
        this.label = label;
        this.argb = argb;
        this.game = game;
    }

    public boolean isLight() {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 150;
    }

    /** The survey label for a game colour name, as written by 0.5.4; null if it isn't one. */
    public static SurveyLabel fromName(String name) {
        if (name == null) return null;
        for (SurveyLabel l : values()) if (l.name().equals(name)) return l;
        return null;
    }
}
