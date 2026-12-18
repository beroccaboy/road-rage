package app.roadrage.core;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The one-player game: a target colour, a countdown, and points for catching a car of that
 * colour with a tap near the middle of it. Each catch brings a new target colour.
 * Extras for kids: a colour bingo card for the trip, the odd golden car worth a big bonus
 * whatever its colour, and trip badges. Time is passed in, so the rules can be tested without a clock.
 */
public final class Game {
    public static final long ROUND_MS = 30_000L;
    /** How close to the middle of the car a tap must be, as a share of half its size. */
    public static final float DIRECT_HIT = 0.7f;
    /**
     * Smallest touch target, as a share of the picture's width and height. A distant car can be
     * a few pixels across, smaller than a child's fingertip, so its tap zone grows to this size.
     */
    public static final float MIN_TOUCH_W = 0.09f, MIN_TOUCH_H = 0.07f;
    public static final int MAX_STREAK_BONUS = 4;
    public static final int GOLDEN_POINTS = 25;
    /** Chance that a newly spotted car is golden, once enough cars have gone by since the last one. */
    public static final float GOLDEN_CHANCE = 0.06f;
    public static final int SIGHTINGS_BETWEEN_GOLDEN = 8;
    /** After this many cars with no golden one, the next car is golden for sure, so a quiet trip still gets one. */
    public static final int GOLDEN_GUARANTEE = 30;
    public static final long SPEEDY_MS = 5_000L;
    public static final int RAINBOW_COLOURS = 6;

    private final Random random;
    private final ScoreTable scores = new ScoreTable();
    private final TargetPicker picker;
    private final int[] caughtByColour = new int[CarColour.values().length];
    private final Set<Badge> badges = EnumSet.noneOf(Badge.class);
    private BingoCard bingo;

    private CarColour target;
    private long roundStartedAt, roundEndsAt;
    private int score;
    private int streak;
    private int bestStreak;
    private int catches;
    private int timeouts;
    private int goldenCaught;
    private int sightingsSinceGolden;
    private boolean playing;

    public Game(Random random) {
        this.random = random;
        picker = new TargetPicker(random);
        bingo = new BingoCard(random);
    }

    public void start(long now) {
        playing = true;
        score = 0;
        streak = 0;
        bestStreak = 0;
        catches = 0;
        timeouts = 0;
        goldenCaught = 0;
        sightingsSinceGolden = 0;
        badges.clear();
        java.util.Arrays.fill(caughtByColour, 0);
        bingo = new BingoCard(random);
        newTarget(now);
    }

    public void stop() { playing = false; }

    private long pausedAt = -1;

    /** Freezes the round clock, for when the app goes into the background. */
    public void pause(long now) {
        if (playing && pausedAt < 0) pausedAt = now;
    }

    /** Restarts the round clock, giving back the time spent paused. */
    public void resume(long now) {
        if (pausedAt < 0) return;
        long away = Math.max(0, now - pausedAt);
        roundStartedAt += away;
        roundEndsAt += away;
        pausedAt = -1;
    }

    public boolean isPaused() { return pausedAt >= 0; }

    /** Call when the tracker confirms a new vehicle. */
    public void onSighting(CarColour c, long now) {
        scores.addSighting(c);
        picker.addSighting(c, now);
    }

    /** Call when the tracker confirms a new vehicle; this one may also turn golden. */
    public void onSighting(Track t, long now) {
        onSighting(t.colour(), now);
        sightingsSinceGolden++;
        if (playing && (sightingsSinceGolden >= GOLDEN_GUARANTEE
                || (sightingsSinceGolden >= SIGHTINGS_BETWEEN_GOLDEN && random.nextFloat() < GOLDEN_CHANCE))) {
            t.golden = true;
            sightingsSinceGolden = 0;
        }
    }

    /** Moves the clock on. Returns true when the round ran out and a new target was set. */
    public boolean tick(long now) {
        if (!playing || pausedAt >= 0 || now < roundEndsAt) return false;
        expire(now);
        return true;
    }

    private void expire(long now) {
        streak = 0;
        timeouts++;
        newTarget(now);
    }

    private void newTarget(long now) {
        target = picker.pick(target, now);
        roundStartedAt = now;
        roundEndsAt = now + ROUND_MS;
    }

    /** Handles a tap at a point in normalised image coordinates. */
    public TapResult tap(float x, float y, List<Track> tracks, long now) {
        if (!playing || pausedAt >= 0) return new TapResult(TapResult.Kind.NOT_PLAYING, null, 0, null);
        // The clock only ticks a few times a second, so apply the deadline here too:
        // a tap after time ran out counts against the new colour, never the old one.
        boolean expired = false;
        if (now >= roundEndsAt) { expire(now); expired = true; }
        TapResult r0 = tapLive(x, y, tracks, now);
        r0.roundExpired = expired;
        return r0;
    }

    private TapResult tapLive(float x, float y, List<Track> tracks, long now) {
        // Several cars can sit under one finger. A car the tap would catch wins over one it
        // wouldn't, so a wrong-colour car in front doesn't steal a fair catch. Otherwise the
        // smaller box wins, as it is usually the nearer car in front.
        Track hit = null;
        int hitRank = -1;
        for (Track t : tracks) {
            if (t.getMissedFrames() > 2) continue; // not on screen right now
            Box zone = t.box.atLeast(MIN_TOUCH_W, MIN_TOUCH_H);
            if (!zone.contains(x, y)) continue;
            int rank = 0;
            if (!t.caught && (t.golden || t.matches(target))) rank = zone.containsInner(x, y, DIRECT_HIT) ? 2 : 1;
            if (rank > hitRank || (rank == hitRank && t.box.area() < hit.box.area())) { hit = t; hitRank = rank; }
        }
        if (hit == null) return new TapResult(TapResult.Kind.MISSED, null, 0, null);
        // A pale car that could be either White or Grey in hard sun is caught as the colour asked for.
        CarColour c = hit.matches(target) ? target : hit.colour();
        if (hit.caught) return new TapResult(TapResult.Kind.ALREADY_CAUGHT, hit, 0, c);
        boolean golden = hit.golden;
        if (c != target && !golden) {
            // The streak stays: reading paint colour from a camera isn't perfect, and a child
            // shouldn't lose their run because the game saw orange where they saw red.
            return new TapResult(TapResult.Kind.WRONG_COLOUR, hit, 0, c);
        }
        if (!hit.box.atLeast(MIN_TOUCH_W, MIN_TOUCH_H).containsInner(x, y, DIRECT_HIT)) {
            return new TapResult(TapResult.Kind.NOT_CENTRED, hit, 0, c);
        }
        int base = golden ? GOLDEN_POINTS : scores.points(c);
        int points = Math.round(base * (1f + Math.min(streak, MAX_STREAK_BONUS) * 0.25f));
        TapResult r = new TapResult(TapResult.Kind.CAUGHT, hit, points, c);
        r.golden = golden;
        hit.caught = true;
        hit.caughtAtMs = now;
        streak++;
        bestStreak = Math.max(bestStreak, streak);
        catches++;
        caughtByColour[c.ordinal()]++;
        if (golden) goldenCaught++;

        BingoCard.Mark mark = bingo.mark(c);
        r.bingoLines = mark.newLines;
        r.bingoFull = mark.nowFull;
        r.bingoBonus = mark.bonus();
        r.points += r.bingoBonus;
        score += r.points;

        boolean wasTarget = c == target;
        if (wasTarget && now - roundStartedAt <= SPEEDY_MS) award(Badge.SPEEDY, r);
        award(Badge.FIRST_CATCH, r);
        if (streak >= 5) award(Badge.STREAK_5, r);
        if (coloursCaught() >= RAINBOW_COLOURS) award(Badge.RAINBOW, r);
        if (c.basePoints >= 8) award(Badge.RARE_FIND, r);
        if (golden) award(Badge.GOLDEN, r);
        if (mark.newLines > 0) award(Badge.BINGO, r);
        if (mark.nowFull) award(Badge.FULL_HOUSE, r);

        // A golden car is a bonus: the hunt for the target colour carries on.
        if (wasTarget) newTarget(now);
        return r;
    }

    private void award(Badge b, TapResult r) {
        if (badges.add(b)) r.newBadges.add(b);
    }

    public int coloursCaught() {
        int n = 0;
        for (int k : caughtByColour) if (k > 0) n++;
        return n;
    }

    public CarColour target() { return target; }
    public int pointsFor(CarColour c) { return scores.points(c); }
    /** Time left in the round; it stands still while the game is paused. */
    public long msLeft(long now) { return Math.max(0, roundEndsAt - (pausedAt >= 0 ? pausedAt : now)); }
    public int score() { return score; }
    public int streak() { return streak; }
    public int bestStreak() { return bestStreak; }
    public int catches() { return catches; }
    public int timeouts() { return timeouts; }
    public int goldenCaught() { return goldenCaught; }
    public int caught(CarColour c) { return caughtByColour[c.ordinal()]; }
    public boolean isPlaying() { return playing; }
    public ScoreTable scoreTable() { return scores; }
    public BingoCard bingo() { return bingo; }
    public Set<Badge> badges() { return EnumSet.copyOf(badges.isEmpty() ? EnumSet.noneOf(Badge.class) : badges); }
}
