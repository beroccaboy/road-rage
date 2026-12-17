package app.roadrage.android;

import android.content.Context;
import android.content.SharedPreferences;

import app.roadrage.core.Badge;
import app.roadrage.core.CarColour;

/** The player's collection and best score, kept on the phone only. */
final class Collection {
    private final SharedPreferences prefs;

    Collection(Context context) {
        prefs = context.getSharedPreferences("collection", Context.MODE_PRIVATE);
    }

    /**
     * Counts are kept per kind, as a plain key, so later kinds (body types, or animals where
     * only one of each counts) can use the same store. Car colours use "car_colour:RED" and so on.
     */
    int count(String kind) { return prefs.getInt("caught_" + kind, 0); }

    void add(String kind) { prefs.edit().putInt("caught_" + kind, count(kind) + 1).apply(); }

    /** True when at least one of this kind has been caught, for "one of each kind" collections. */
    boolean has(String kind) { return count(kind) > 0; }

    static String kindOf(CarColour c) { return "car_colour:" + c.name(); }

    /** Silver was its own colour up to 0.4.2; those catches now count as Grey. */
    static final String OLD_SILVER = "car_colour:SILVER";

    int count(CarColour c) {
        int n = count(kindOf(c));
        if (c == CarColour.GREY) n += count(OLD_SILVER);
        return n;
    }

    int total() {
        int n = 0;
        for (CarColour c : CarColour.values()) n += count(c);
        return n;
    }

    void addCatch(CarColour c) { add(kindOf(c)); }

    boolean hasBadge(Badge b) { return prefs.getBoolean("badge_" + b.name(), false); }

    /** Saves a badge and says whether it was new for this phone. */
    boolean addBadge(Badge b) {
        if (hasBadge(b)) return false;
        prefs.edit().putBoolean("badge_" + b.name(), true).apply();
        return true;
    }

    int bestScore() { return prefs.getInt("best_score", 0); }

    /** Saves the score if it beats the best, and says whether it did. */
    boolean offerScore(int score) {
        if (score <= bestScore()) return false;
        prefs.edit().putInt("best_score", score).apply();
        return true;
    }
}
