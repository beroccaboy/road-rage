package app.roadrage.core;

/**
 * What the tester says a car really is, in the colour survey. The game's colours plus Silver,
 * which the game folds into Grey: the survey keeps it apart so White, Silver and Grey can be
 * told apart in the data (RR-024). Other is a colour that fits none of them (a pearly
 * white-blue, say): it has no game colour, and the record keeps the tester's short name for it.
 * Not sure is a null label.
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
    PURPLE("Purple", 0xFF8E44D1, CarColour.PURPLE),
    OTHER("Other", 0xFF5C6B80, null);

    public final String label;
    public final int argb;
    /** The game colour this counts as when scoring the game: Silver plays as Grey; Other has none. */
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

    /** The survey label for a game colour, so "Right" can label a car as the app read it. */
    public static SurveyLabel of(CarColour c) {
        if (c == null) return null;
        for (SurveyLabel l : values()) if (l.game == c && l != SILVER) return l;
        return null;
    }

    /**
     * A tester's name for an Other colour, kept short and plain: letters, spaces and hyphens,
     * at most 30 characters. Anything else is dropped. Empty if nothing is left.
     */
    public static String cleanName(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < 30; i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '-') b.append(Character.toLowerCase(c));
            else if (c == ' ' && b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
        }
        return b.toString().trim();
    }

    /** The survey label for a game colour name, as written by 0.5.4; null if it isn't one. */
    public static SurveyLabel fromName(String name) {
        if (name == null) return null;
        for (SurveyLabel l : values()) if (l.name().equals(name)) return l;
        return null;
    }
}
