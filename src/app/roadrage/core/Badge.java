package app.roadrage.core;

/** Trip badges, earned during a game and kept in the collection. */
public enum Badge {
    FIRST_CATCH("First catch", "Caught your first car"),
    SPEEDY("Speedy", "Caught a car within 5 seconds of its colour coming up"),
    STREAK_5("On a roll", "Caught 5 cars in a row, each before its time ran out"),
    RAINBOW("Rainbow", "Caught 6 different colours in one trip"),
    RARE_FIND("Rare find", "Caught a green, orange, yellow or purple car"),
    GOLDEN("Golden car", "Caught a golden car"),
    BINGO("Bingo", "Finished a line on your colour bingo card"),
    FULL_HOUSE("Full house", "Filled your whole bingo card");

    public final String title;
    public final String description;

    Badge(String title, String description) { this.title = title; this.description = description; }
}
