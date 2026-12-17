package app.roadrage.core;

/**
 * The colours the game can ask for. basePoints reflects how rare the colour is on Australian roads.
 * Kept to colours a young child names without thinking: silver and grey are one colour, Grey,
 * and off-whites count as White.
 */
public enum CarColour {
    WHITE("White", 0xFFF4F4F4, 1),
    GREY("Grey", 0xFF9A9EA6, 1),
    BLACK("Black", 0xFF1E1E1E, 2),
    RED("Red", 0xFFD7263D, 4),
    BLUE("Blue", 0xFF1F5FD6, 4),
    BROWN("Brown", 0xFF8A5A33, 6),
    GREEN("Green", 0xFF2E9E4A, 8),
    ORANGE("Orange", 0xFFFF8A1F, 10),
    YELLOW("Yellow", 0xFFFFD320, 10),
    PURPLE("Purple", 0xFF8E44D1, 15);

    public final String label;
    public final int argb;
    public final int basePoints;

    /** Two letters for the colour, shown with the swatch so the colour never has to be told by eye alone. */
    public String shortLabel() {
        switch (this) {
            case BLACK: return "Bk";
            case BLUE: return "Bl";
            case BROWN: return "Br";
            case GREY: return "Gy";
            case GREEN: return "Gn";
            default: return label.substring(0, 2);
        }
    }

    CarColour(String label, int argb, int basePoints) {
        this.label = label;
        this.argb = argb;
        this.basePoints = basePoints;
    }

    /** True when text drawn on top of this colour should be dark. */
    public boolean isLight() {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 150;
    }
}
