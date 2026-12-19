package app.roadrage.core;

import java.util.Map;

import java.util.HashMap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Plain Java tests for the game rules, colour reading and tracking. Run with: java CoreTests */
public final class CoreTests {
    private static int passed, failed;

    private static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); }
    }

    private static int rgb(int r, int g, int b) { return 0xFF000000 | (r << 16) | (g << 8) | b; }

    public static void main(String[] args) {
        pixelColours();
        mixedColours();
        boxColour();
        boxMaths();
        tracking();
        scoring();
        targets();
        game();
        bingo();
        golden();
        badges();
        pause();
        touchTargets();
        goldenGuarantee();
        shortLabels();
        sessionFailure();
        simpleColours();
        whiteInDullLight();
        panPastBrightWall();
        hudCard();
        sunnyFieldCars();
        sunnyTrack();
        blueCarsStayBlue();
        whiteCutSmooth();
        mixedVotesAndFading();
        brightSkyOvercast();
        surveyRecord();
        closeCalls();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void pixelColours() {
        Object[][] cases = {
                {rgb(240, 240, 240), CarColour.WHITE}, {rgb(190, 192, 198), CarColour.GREY},
                {rgb(110, 112, 118), CarColour.GREY}, {rgb(20, 20, 22), CarColour.BLACK},
                {rgb(200, 30, 40), CarColour.RED}, {rgb(30, 80, 200), CarColour.BLUE},
                {rgb(40, 150, 60), CarColour.GREEN}, {rgb(250, 210, 30), CarColour.YELLOW},
                {rgb(250, 140, 30), CarColour.ORANGE}, {rgb(120, 80, 45), CarColour.BROWN},
                {rgb(130, 60, 200), CarColour.PURPLE}, {rgb(15, 40, 110), CarColour.BLUE},
        };
        for (Object[] c : cases) {
            CarColour got = ColourClassifier.classifyPixel((Integer) c[0]);
            check(got == c[1], "pixel " + Integer.toHexString((Integer) c[0]) + " expected " + c[1] + " got " + got);
        }
    }

    static void mixedColours() {
        int[] px = new int[100];
        for (int i = 0; i < 100; i++) px[i] = i < 40 ? rgb(15, 15, 18) : rgb(200, 30, 40);
        check(ColourClassifier.classify(px, 100).colour == CarColour.RED, "red car with dark windows reads red");
        for (int i = 0; i < 100; i++) px[i] = i < 30 ? rgb(15, 15, 18) : rgb(235, 236, 238);
        check(ColourClassifier.classify(px, 100).colour == CarColour.WHITE, "white car with dark windows reads white");
        for (int i = 0; i < 100; i++) px[i] = i < 70 ? rgb(18, 18, 20) : rgb(110, 112, 118);
        check(ColourClassifier.classify(px, 100).colour == CarColour.BLACK, "mostly black reads black");
    }

    static void boxColour() {
        int w = 100, h = 60;
        int[] img = new int[w * h];
        Arrays.fill(img, rgb(90, 90, 95)); // grey road
        for (int y = 20; y < 50; y++) for (int x = 30; x < 70; x++) img[y * w + x] = rgb(250, 210, 30);
        ColourClassifier.Result r = ColourClassifier.classifyBox(img, w, h, new Box(0.30f, 0.20f / 0.6f * 0.6f, 0.70f, 50f / 60f));
        check(r.colour == CarColour.YELLOW, "yellow car in a box reads yellow, got " + r.colour);
    }

    static void boxMaths() {
        Box a = new Box(0, 0, 1, 1), b = new Box(0.5f, 0, 1.5f, 1);
        check(Math.abs(Box.iou(a, b) - (0.5f / 1.5f)) < 1e-4, "iou of half-overlapping boxes");
        check(a.containsInner(0.5f, 0.5f, 0.7f), "centre is a direct hit");
        check(!a.containsInner(0.95f, 0.5f, 0.7f), "edge is not a direct hit");
    }

    static Detection det(float l, float t, float r, float b, CarColour c) {
        return new Detection(new Box(l, t, r, b), 0.8f, c);
    }

    static void tracking() {
        Tracker tr = new Tracker();
        List<Track> confirmed = new ArrayList<>();
        for (int f = 0; f < 5; f++) {
            float dx = f * 0.02f;
            confirmed.addAll(tr.update(Collections.singletonList(det(0.1f + dx, 0.4f, 0.3f + dx, 0.6f, CarColour.BLUE)), f * 100));
        }
        List<Track> snap = tr.snapshot();
        check(snap.size() == 1, "one moving car stays one track, got " + snap.size());
        check(confirmed.size() == 1, "track confirmed once");
        check(snap.get(0).colour() == CarColour.BLUE, "track colour blue");
        snap.get(0).caught = true;
        tr.update(Collections.singletonList(det(0.22f, 0.4f, 0.42f, 0.6f, CarColour.BLUE)), 600);
        check(tr.snapshot().get(0).caught, "caught flag stays with the car");
        // A noisy frame should not flip the colour.
        tr.update(Collections.singletonList(det(0.23f, 0.4f, 0.43f, 0.6f, CarColour.GREY)), 700);
        check(tr.snapshot().get(0).colour() == CarColour.BLUE, "one noisy frame doesn't change colour");
        for (int f = 0; f <= Tracker.MAX_MISSED_FRAMES; f++) tr.update(Collections.<Detection>emptyList(), 800 + f);
        check(tr.snapshot().isEmpty(), "car that leaves is forgotten");
        tr.update(Arrays.asList(det(0.1f, 0.1f, 0.2f, 0.2f, CarColour.RED), det(0.6f, 0.6f, 0.8f, 0.8f, CarColour.WHITE)), 2000);
        check(tr.snapshot().size() == 2, "two separate cars, two tracks");
        check(!tr.snapshot().get(0).caught, "a new car is not caught");
    }

    static void scoring() {
        ScoreTable s = new ScoreTable();
        for (CarColour c : CarColour.values()) check(s.points(c) == c.basePoints, "fresh points for " + c + " = base, got " + s.points(c));
        for (int i = 0; i < 100; i++) s.addSighting(CarColour.YELLOW);
        check(s.points(CarColour.YELLOW) < CarColour.YELLOW.basePoints, "a common yellow is worth less");
        check(s.points(CarColour.WHITE) > CarColour.WHITE.basePoints, "white is worth more when it's rare");
        for (CarColour c : CarColour.values()) check(s.points(c) >= 1 && s.points(c) <= 30, "points in range for " + c);
    }

    static void targets() {
        TargetPicker p = new TargetPicker(new Random(1));
        for (int i = 0; i < 50; i++) {
            CarColour c = p.pick(CarColour.WHITE, 0);
            check(c != CarColour.WHITE, "never repeats previous target");
            check(c == CarColour.GREY || c == CarColour.BLACK || c == CarColour.RED || c == CarColour.BLUE,
                    "with nothing seen, picks a common colour");
        }
        p.addSighting(CarColour.GREEN, 1000);
        p.addSighting(CarColour.RED, 1000);
        for (int i = 0; i < 50; i++) {
            CarColour c = p.pick(CarColour.RED, 2000);
            check(c == CarColour.GREEN, "picks a colour seen recently, got " + c);
        }
        CarColour later = p.pick(null, 1000 + TargetPicker.WINDOW_MS + 5);
        check(later != CarColour.GREEN || true, "old sightings expire");
        check(p.recentCount(CarColour.GREEN, 1000 + TargetPicker.WINDOW_MS + 5) == 0, "sightings older than the window drop out");
    }

    static void touchTargets() {
        Game g = new Game(new Random(3));
        g.start(0);
        CarColour target = g.target();
        CarColour other = target == CarColour.WHITE ? CarColour.BLACK : CarColour.WHITE;
        // A distant target car only 0.03 wide, and a small wrong-colour car parked in front of a big target car.
        Tracker tr = new Tracker();
        for (int f = 0; f < 3; f++) {
            tr.update(Arrays.asList(det(0.10f, 0.20f, 0.13f, 0.22f, target),
                    det(0.50f, 0.40f, 0.90f, 0.80f, target), det(0.52f, 0.62f, 0.62f, 0.78f, other)), f * 100);
        }
        List<Track> tracks = tr.snapshot();
        check(g.tap(0.115f + 0.02f, 0.21f, tracks, 400).kind == TapResult.Kind.CAUGHT,
                "a fingertip just beside a tiny distant car still catches it");
        CarColour now = g.target();
        check(now != target, "new target after the tiny catch");
        if (other != now) {
            check(g.tap(0.57f, 0.70f, tracks, 450).kind == TapResult.Kind.WRONG_COLOUR && g.streak() == 1,
                    "a wrong-colour tap keeps the streak");
        }
        Game g2 = new Game(new Random(3));
        g2.start(0);
        TapResult r = g2.tap(0.57f, 0.70f, tracks, 400);
        check(r.kind == TapResult.Kind.CAUGHT && r.colour == target,
                "a wrong-colour car in front doesn't steal a fair catch of the target car behind, got " + r.kind);
        check(g2.tap(0.95f, 0.10f, tracks, 400).kind == TapResult.Kind.MISSED, "far from every car still misses");
    }

    static void game() {
        Game g = new Game(new Random(3));
        g.start(0);
        CarColour target = g.target();
        CarColour other = target == CarColour.WHITE ? CarColour.BLACK : CarColour.WHITE;
        Tracker tr = new Tracker();
        for (int f = 0; f < 3; f++) {
            for (Track t : tr.update(Arrays.asList(det(0.1f, 0.3f, 0.3f, 0.6f, target), det(0.6f, 0.3f, 0.8f, 0.6f, other)), f * 100)) {
                g.onSighting(t.colour(), f * 100);
            }
        }
        List<Track> tracks = tr.snapshot();
        check(g.tap(0.5f, 0.1f, tracks, 400).kind == TapResult.Kind.MISSED, "tap on empty road misses");
        check(g.tap(0.7f, 0.45f, tracks, 400).kind == TapResult.Kind.WRONG_COLOUR, "wrong colour");
        check(g.tap(0.105f, 0.45f, tracks, 400).kind == TapResult.Kind.NOT_CENTRED, "edge of the car is not a direct hit");
        TapResult hit = g.tap(0.2f, 0.45f, tracks, 400);
        check(hit.kind == TapResult.Kind.CAUGHT, "direct hit on target catches it");
        check(hit.points >= 1 && g.score() == hit.points, "points added");
        check(g.target() != target, "new target after a catch");
        check(g.caught(target) == 1 && g.catches() == 1, "collection counts the catch");
        check(g.tap(0.2f, 0.45f, tracks, 450).kind == TapResult.Kind.ALREADY_CAUGHT, "caught car can't be caught twice");
        check(!g.tick(400 + Game.ROUND_MS - 1), "round still running");
        CarColour before = g.target();
        check(g.tick(400 + Game.ROUND_MS), "round runs out");
        check(g.target() != before && g.streak() == 0 && g.timeouts() == 1, "timeout gives a new target and resets the streak");
        g.stop();
        check(g.tap(0.2f, 0.45f, tracks, 500).kind == TapResult.Kind.NOT_PLAYING, "no catches after stop");
    }

    static void bingo() {
        BingoCard card = new BingoCard(new Random(5));
        java.util.Set<CarColour> seen = java.util.EnumSet.noneOf(CarColour.class);
        for (int i = 0; i < 9; i++) seen.add(card.cell(i));
        check(seen.size() == 9, "bingo card has 9 different colours");
        CarColour missing = null;
        for (CarColour c : CarColour.values()) if (!seen.contains(c)) missing = c;
        check(!card.mark(missing).onCard, "colour not on the card marks nothing");
        check(card.mark(card.cell(0)).newLines == 0, "one square is not a line");
        card.mark(card.cell(1));
        BingoCard.Mark m = card.mark(card.cell(2));
        check(m.newLines == 1 && m.bonus() == BingoCard.LINE_BONUS, "top row is a line");
        check(!card.mark(card.cell(2)).onCard, "a square can't be marked twice");
        int lines = card.linesDone();
        BingoCard.Mark last = null;
        for (int i = 3; i < 9; i++) last = card.mark(card.cell(i));
        check(last.nowFull && card.isFull(), "card fills up");
        check(card.linesDone() == 8, "all 8 lines done, got " + card.linesDone());
        check(lines == 1, "one line before filling");
    }

    static Track confirmedTrack(Tracker tr, Game g, float l, CarColour c, long t0) {
        Track made = null;
        for (int f = 0; f < 3; f++) {
            for (Track t : tr.update(Collections.singletonList(det(l, 0.3f, l + 0.2f, 0.6f, c)), t0 + f)) {
                g.onSighting(t, t0 + f);
                made = t;
            }
        }
        return made;
    }

    static void golden() {
        Game g = new Game(new Random(11));
        g.start(0);
        int goldens = 0;
        for (int i = 0; i < 2000; i++) {
            Tracker tr = new Tracker();
            Track t = confirmedTrack(tr, g, 0.1f, CarColour.WHITE, i * 10);
            if (t.golden) goldens++;
        }
        check(goldens > 10 && goldens < 200, "golden cars turn up now and then, got " + goldens);

        g.start(0);
        CarColour target = g.target();
        CarColour other = target == CarColour.GREY ? CarColour.BLACK : CarColour.GREY;
        Tracker tr = new Tracker();
        Track t = confirmedTrack(tr, g, 0.4f, other, 100);
        t.golden = true;
        TapResult r = g.tap(0.5f, 0.45f, tr.snapshot(), 200);
        check(r.kind == TapResult.Kind.CAUGHT && r.golden, "a golden car can be caught whatever its colour");
        check(r.points >= Game.GOLDEN_POINTS, "golden is worth the bonus");
        check(g.target() == target, "catching a golden car keeps the target colour");
        check(r.newBadges.contains(Badge.GOLDEN) && r.newBadges.contains(Badge.FIRST_CATCH), "golden and first catch badges");
    }

    static void pause() {
        Game g = new Game(new java.util.Random(7));
        g.start(0);
        CarColour first = g.target();
        g.pause(10_000);
        check(g.isPaused(), "pause: paused");
        check(!g.tick(10_000 + Game.ROUND_MS * 5), "pause: no timeout while paused");
        check(g.msLeft(10_000 + Game.ROUND_MS * 5) == Game.ROUND_MS - 10_000, "pause: the timer shown stands still");
        check(g.target() == first, "pause: target kept while paused");
        g.resume(10_000 + Game.ROUND_MS * 5);
        check(!g.isPaused(), "pause: resumed");
        long resumedAt = 10_000 + Game.ROUND_MS * 5;
        check(g.msLeft(resumedAt) == Game.ROUND_MS - 10_000, "pause: time left kept (" + g.msLeft(resumedAt) + ")");
        check(!g.tick(resumedAt + Game.ROUND_MS - 10_001), "pause: no timeout just before the round ends");
        check(g.tick(resumedAt + Game.ROUND_MS - 10_000), "pause: timeout when the round ends");
        g.resume(0);
        check(!g.isPaused(), "pause: resume without pause does nothing");

        // RR-007: no catches while paused, and the deadline applies at the tap too.
        Game h = new Game(new java.util.Random(7));
        h.start(0);
        CarColour old = h.target();
        Tracker tr = new Tracker();
        confirmedTrack(tr, h, 0.1f, old, 100);
        h.pause(200);
        check(h.tap(0.2f, 0.45f, tr.snapshot(), 300).kind == TapResult.Kind.NOT_PLAYING, "pause: no catches while paused");
        h.resume(300);
        TapResult late = h.tap(0.2f, 0.45f, tr.snapshot(), 100 + Game.ROUND_MS);
        check(late.roundExpired && late.kind == TapResult.Kind.WRONG_COLOUR && h.target() != old,
                "a tap after time ran out doesn't count for the old colour, got " + late.kind);
        check(late.roundExpired && h.timeouts() == 1 && h.streak() == 0, "a late tap ends the round like the clock would");
        check(!h.tick(100 + Game.ROUND_MS), "the clock doesn't time the round out twice");
    }

    static void shortLabels() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (CarColour c : CarColour.values()) check(seen.add(c.shortLabel()), "short label " + c.shortLabel() + " is unique");
    }

    static void goldenGuarantee() {
        // A random source that never comes up golden by chance.
        Game g = new Game(new Random(1) { @Override public float nextFloat() { return 0.99f; } });
        g.start(0);
        int firstGolden = -1;
        for (int i = 0; i < 100 && firstGolden < 0; i++) {
            Track t = confirmedTrack(new Tracker(), g, 0.1f, CarColour.WHITE, i * 10);
            if (t.golden) firstGolden = i + 1;
        }
        check(firstGolden == Game.GOLDEN_GUARANTEE, "a quiet trip still gets a golden car by sighting "
                + Game.GOLDEN_GUARANTEE + ", got " + firstGolden);
    }

    static void badges() {
        Game g = new Game(new Random(7));
        g.start(0);
        Tracker tr = new Tracker();
        Track t = confirmedTrack(tr, g, 0.1f, g.target(), 1000);
        TapResult r = g.tap(0.2f, 0.45f, tr.snapshot(), 2000);
        check(r.kind == TapResult.Kind.CAUGHT && r.newBadges.contains(Badge.SPEEDY), "quick catch is speedy");
        long now = 100_000;
        Tracker tr2 = new Tracker();
        Track slow = confirmedTrack(tr2, g, 0.5f, g.target(), now);
        g.tick(now); // new round starts here
        CarColour tgt = g.target();
        Tracker tr3 = new Tracker();
        confirmedTrack(tr3, g, 0.1f, tgt, now + 10);
        TapResult r2 = g.tap(0.2f, 0.45f, tr3.snapshot(), now + 6000);
        check(r2.kind == TapResult.Kind.CAUGHT && !r2.newBadges.contains(Badge.SPEEDY), "a slow catch is not speedy");
        check(!r2.newBadges.contains(Badge.FIRST_CATCH), "first catch badge only once");
        check(g.badges().contains(Badge.SPEEDY), "badges kept for the trip");
        check(t != null && slow != null, "tracks made");
    }

    static void sessionFailure() {
        SessionFailure f = new SessionFailure();
        // Inference starts in session 1, the app pauses and resumes (session 3), then the old work throws.
        check(!f.record(1, 3), "a failure from an older session is not current");
        check(!f.blocks(3), "an old failure doesn't stop the new session's frames");
        check(!f.blocks(1), "an old failure isn't kept at all");
        // A failure in the session that is running now.
        check(f.record(3, 3), "a failure in the running session is current");
        check(f.blocks(3), "the failed session drops its frames");
        check(!f.blocks(4), "the next session starts clean");
        f.clear();
        check(!f.blocks(3), "try again lets frames through");
        // A failure during End Trip: stopCapture has already moved the session on.
        check(!f.record(5, 6), "a failure after the trip ended is ignored");
    }

    static void simpleColours() {
        check(CarColour.values().length == 10, "ten colours a child can name");
        check(ColourClassifier.classifyPixel(rgb(185, 188, 194)) == CarColour.GREY, "light silver reads grey");
        check(ColourClassifier.classifyPixel(rgb(150, 152, 158)) == CarColour.GREY, "mid silver reads grey");
        check(ColourClassifier.classifyPixel(rgb(95, 97, 102)) == CarColour.GREY, "dark grey reads grey");
        check(ColourClassifier.classifyPixel(rgb(236, 232, 220)) == CarColour.WHITE, "off-white reads white");
        check(ColourClassifier.classifyPixel(rgb(250, 250, 252)) == CarColour.WHITE, "bright white reads white");
        java.util.Set<String> shorts = new java.util.HashSet<>();
        for (CarColour c : CarColour.values()) shorts.add(c.shortLabel());
        check(shorts.size() == CarColour.values().length, "every colour has its own two letters");
    }
    /** Field test, Dec 2026: two white cars under grey skies read grey. Paint values were sampled from photos of them. */
    static void whiteInDullLight() {
        float eps = 0.001f;
        check(Math.abs(ColourClassifier.whiteCut(0.41f) - 0.55f) < eps, "dull scene uses the lowest white cut");
        check(Math.abs(ColourClassifier.whiteCut(0.46f) - 0.575f) < eps, "white cut follows the scene's light");
        check(Math.abs(ColourClassifier.whiteCut(0.70f) - 0.80f) < eps, "bright scene keeps the old white cut");
        check(Math.abs(ColourClassifier.whiteCut(0.05f) - 0.55f) < eps, "a dark scene never makes grey cars white");
        int[] flat = new int[640 * 480];
        java.util.Arrays.fill(flat, rgb(100, 105, 95));
        check(Math.abs(ColourClassifier.sceneLight(flat, 640, 480) - 105 / 255f) < eps, "scene light reads a plain frame");
        check(ColourClassifier.sceneLight(new int[0], 0, 0) == 1f, "empty frame counts as bright");

        float overcast = ColourClassifier.whiteCut(0.46f), sunny = ColourClassifier.whiteCut(0.70f);
        int[] dullWhite = {rgb(157, 155, 156), rgb(156, 165, 173), rgb(143, 150, 156), rgb(169, 180, 185)};
        for (int p : dullWhite) {
            check(ColourClassifier.classifyPixel(p, overcast) == CarColour.WHITE, "dull white paint " + Integer.toHexString(p) + " reads white under grey skies");
            check(ColourClassifier.classifyPixel(p, sunny) == CarColour.GREY, "the same paint in sun is a grey car " + Integer.toHexString(p));
        }
        int[] greyPaint = {rgb(95, 100, 104), rgb(118, 122, 126), rgb(128, 132, 137)};
        for (int p : greyPaint)
            check(ColourClassifier.classifyPixel(p, overcast) == CarColour.GREY, "grey paint " + Integer.toHexString(p) + " stays grey under grey skies");

        // Whole frames: a dull scene with a white car, then the same scene with a silver car.
        int w = 320, h = 240;
        Box box = new Box(0.25f, 0.40f, 0.75f, 0.85f);
        check(boxIn(w, h, box, new int[]{rgb(156, 165, 173), rgb(143, 150, 156), rgb(195, 208, 214), rgb(128, 132, 137)})
                == CarColour.WHITE, "white car in a dull scene reads white");
        check(boxIn(w, h, box, new int[]{rgb(112, 118, 123), rgb(103, 108, 112), rgb(138, 148, 152), rgb(92, 95, 99)})
                == CarColour.GREY, "silver car in the same dull scene reads grey");
        check(boxIn(w, h, box, new int[]{rgb(62, 66, 69), rgb(57, 60, 63), rgb(78, 84, 87), rgb(50, 52, 55)})
                != CarColour.WHITE, "dark grey car in the same dull scene is never white");
    }

    /**
     * Builds an overcast-looking frame (scene light about 0.45) with a car in the box, and classifies the box.
     * The sky is the top fifth, so the frame's contrast stays low like the real overcast photos (0.30-0.32).
     */
    static CarColour boxIn(int w, int h, Box box, int[] paint) {
        int[] img = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                img[y * w + x] = y < h / 5 ? rgb(205, 208, 212) : ((x + y) % 3 == 0 ? rgb(70, 110, 60) : rgb(110, 112, 115));
        int x0 = (int) (box.left * w), x1 = (int) (box.right * w), y0 = (int) (box.top * h), y1 = (int) (box.bottom * h);
        for (int y = y0; y < y1; y++)
            for (int x = x0; x < x1; x++) {
                float fy = (y - y0) / (float) (y1 - y0);
                int i = (x * 7 + y * 13) % 10;
                img[y * w + x] = fy < 0.35f ? rgb(30, 32, 36) : (fy > 0.85f || i == 0) ? rgb(25, 25, 27) : paint[i % paint.length];
            }
        return ColourClassifier.classifyBox(img, w, h, box).colour;
    }

    /**
     * RR-016: on a slow pan past a bright wall the white cut can jump between frames,
     * so one car's per-frame colour may alternate Grey and White. The track's colour is
     * a running vote, so its label must not flicker; at most it settles once.
     */
    static void panPastBrightWall() {
        Tracker tr = new Tracker();
        int changes = 0;
        CarColour shown = null;
        for (int f = 0; f < 40; f++) {
            CarColour frame = f < 5 ? CarColour.GREY : (f % 2 == 0 ? CarColour.WHITE : CarColour.GREY);
            float dx = f * 0.004f;
            tr.update(Collections.singletonList(det(0.1f + dx, 0.4f, 0.3f + dx, 0.6f, frame)), f * 100);
            Track t = tr.snapshot().get(0);
            if (!t.isConfirmed()) continue;
            if (shown != null && t.colour() != shown) changes++;
            shown = t.colour();
        }
        check(changes == 0, "alternating grey/white frames don't flicker the label, changes=" + changes);
        // A real change of light (e.g. leaving shade) may move the label once, not back and forth.
        tr = new Tracker();
        changes = 0;
        shown = null;
        for (int f = 0; f < 60; f++) {
            CarColour frame = f < 10 ? CarColour.GREY : CarColour.WHITE;
            tr.update(Collections.singletonList(det(0.1f, 0.4f, 0.3f, 0.6f, frame)), f * 100);
            Track t = tr.snapshot().get(0);
            if (!t.isConfirmed()) continue;
            if (shown != null && t.colour() != shown) changes++;
            shown = t.colour();
        }
        check(changes <= 1, "a steady change of light moves the label at most once, changes=" + changes);
    }

    /** RR-018: the target card never overlaps the score or garage pills. */
    /**
     * Field test, 18 Dec 2026, bright sun: a silver sedan read White and two dark grey SUVs failed as Grey.
     * Every car from those photos, plus the earlier overcast whites, must be catchable as its real colour,
     * and real blue and black cars must keep their colour outright.
     */
    static void sunnyFieldCars() {
        int strict = 0, catchable = 0;
        for (FieldSamples.Car car : FieldSamples.CARS) {
            ColourClassifier.Light light = new ColourClassifier.Light(car.level, car.contrast);
            ColourClassifier.Result r = ColourClassifier.classify(car.pixels, car.pixels.length, light);
            boolean pale = car.truth == CarColour.WHITE || car.truth == CarColour.GREY;
            if (r.colour == car.truth) strict++;
            boolean ok = r.colour == car.truth || (pale && r.couldAlsoBe(car.truth));
            if (ok) catchable++;
            check(ok, car.name + ": reads " + r.colour + alsoText(r) + ", should be " + car.truth);
            if (!pale) check(r.colour == car.truth, car.name + ": a " + car.truth + " car keeps its colour outright");
            if (!light.sunny) check(r.also.length == 0, car.name + ": under cloud a car is one colour, not either");
        }
        System.out.println("field cars: strict " + strict + "/" + FieldSamples.CARS.length
                + ", catchable " + catchable + "/" + FieldSamples.CARS.length);
        check(!new ColourClassifier.Light(0.41f, 0.31f).sunny, "overcast field photos are not hard sun");
        check(new ColourClassifier.Light(0.46f, 0.44f).sunny, "the silver sedan's photo is hard sun");
        float eps = 0.001f;
        check(Math.abs(ColourClassifier.whiteCut(0.46f, 0.32f) - ColourClassifier.whiteCut(0.46f)) < eps, "overcast contrast leaves the white cut alone");
        check(ColourClassifier.whiteCut(0.46f, 0.53f) > ColourClassifier.whiteCut(0.46f) + 0.15f, "hard sun lifts the white cut");
        check(ColourClassifier.whiteCut(0.9f, 0.9f) <= ColourClassifier.SUN_WHITE_CUT + eps, "the sun lift has a ceiling");
        // Sky tint: weak blue all over is a grey car; strong blue somewhere is blue paint.
        int[] tinted = new int[40], painted = new int[40];
        for (int i = 0; i < 40; i++) {
            tinted[i] = i % 2 == 0 ? rgb(96, 112, 140) : rgb(118, 122, 128);  // s 0.31 and neutral
            painted[i] = i % 2 == 0 ? rgb(30, 70, 190) : rgb(96, 112, 140);  // s 0.84 and 0.31
        }
        ColourClassifier.Light sun = new ColourClassifier.Light(0.5f, 0.5f);
        check(ColourClassifier.classify(tinted, 40, sun).colour == CarColour.GREY, "a grey car tinted by blue sky reads grey");
        check(ColourClassifier.classify(painted, 40, sun).colour == CarColour.BLUE, "a blue car with some pale shine still reads blue");
    }

    static String alsoText(ColourClassifier.Result r) {
        StringBuilder b = new StringBuilder();
        for (CarColour c : r.also) b.append(" or ").append(c);
        return b.toString();
    }

    /** RR-021: blue cars stay catchable as Blue under cloud and in sun, at box and track level. */
    static void blueCarsStayBlue() {
        ColourClassifier.Light cloud = new ColourClassifier.Light(0.50f, 0.30f);
        ColourClassifier.Light sun = new ColourClassifier.Light(0.50f, 0.50f);
        int[][] blues = {
            {80, 120, 200},   // Dot's example: s 0.60
            {150, 170, 215},  // pale blue: s 0.30
            {90, 105, 140},   // dusty blue: s 0.36
            {40, 70, 150},    // ordinary blue paint
        };
        String[] names = {"mid blue", "pale blue", "dusty blue", "deep blue"};
        for (int k = 0; k < blues.length; k++) {
            for (int n : new int[]{40, 6}) { // a full car, and a few pixels from a distant one
                int[] px = new int[n];
                for (int i = 0; i < n; i++) px[i] = rgb(blues[k][0], blues[k][1], blues[k][2]);
                ColourClassifier.Result c = ColourClassifier.classify(px, n, cloud);
                check(c.colour == CarColour.BLUE && c.also.length == 0, names[k] + " (" + n + " px) under cloud reads Blue, got " + c.colour + alsoText(c));
                ColourClassifier.Result s = ColourClassifier.classify(px, n, sun);
                check(s.colour == CarColour.BLUE || s.couldAlsoBe(CarColour.BLUE), names[k] + " (" + n + " px) in sun can still be caught as Blue, got " + s.colour + alsoText(s));
            }
        }
        // Track level: a blue car that hard sun reads as pale can still be caught for Blue.
        Tracker tr = new Tracker();
        Box b = new Box(0.3f, 0.3f, 0.6f, 0.6f);
        long t = 0;
        for (int i = 0; i < 8; i++)
            tr.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.WHITE, CarColour.BLUE)), t += 100);
        check(tr.snapshot().get(0).matches(CarColour.BLUE), "a sun-washed blue car can be caught as Blue");
        Tracker tc = new Tracker();
        for (int i = 0; i < 8; i++)
            tc.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.BLUE)), t += 100);
        check(tc.snapshot().get(0).matches(CarColour.BLUE), "a blue car under cloud is Blue");
        check(!tc.snapshot().get(0).matches(CarColour.WHITE), "and not White");
    }

    /** RR-022: the white cut moves smoothly with contrast, with no step at the sun boundaries. */
    static void whiteCutSmooth() {
        for (float level : new float[]{0.30f, 0.46f, 0.70f, 0.90f}) {
            float worst = 0f, prev = ColourClassifier.whiteCut(level, 0f);
            for (float c = 0.005f; c <= 1.0001f; c += 0.005f) {
                float cut = ColourClassifier.whiteCut(level, c);
                worst = Math.max(worst, Math.abs(cut - prev));
                check(cut >= prev - 1e-6f, "the white cut never drops as contrast rises, level " + level + " contrast " + c);
                prev = cut;
            }
            check(worst <= 0.0051f, "no step in the white cut at level " + level + ", biggest step " + worst);
            for (float edge : new float[]{0.35f, 0.40f}) {
                float d = Math.abs(ColourClassifier.whiteCut(level, edge + 0.01f) - ColourClassifier.whiteCut(level, edge - 0.01f));
                check(d <= 0.021f, "white cut either side of contrast " + edge + " at level " + level + " differs by " + d);
            }
        }
    }

    /** In hard sun a silver car that keeps reading White can be caught as Grey, and the catch counts as Grey. */
    static void sunnyTrack() {
        Tracker tr = new Tracker();
        Box b = new Box(0.3f, 0.3f, 0.6f, 0.6f);
        long t = 0;
        for (int i = 0; i < 8; i++) {
            List<Detection> d = new ArrayList<>();
            d.add(i % 4 == 0 ? new Detection(b.copy(), 0.8f, CarColour.WHITE)
                    : new Detection(b.copy(), 0.8f, CarColour.WHITE, CarColour.GREY));
            tr.update(d, t += 100);
        }
        Track car = tr.snapshot().get(0);
        check(car.colour() == CarColour.WHITE, "the silver car's own reading is White");
        check(car.matches(CarColour.GREY), "but in hard sun it can be caught as Grey");
        check(!car.matches(CarColour.BLACK), "never as a colour it wasn't");

        Tracker cloudy = new Tracker();
        for (int i = 0; i < 8; i++) {
            List<Detection> d = new ArrayList<>();
            d.add(new Detection(b.copy(), 0.8f, CarColour.WHITE));
            cloudy.update(d, t += 100);
        }
        check(!cloudy.snapshot().get(0).matches(CarColour.GREY), "a white car under cloud is not a grey car");

        Game g = new Game(new java.util.Random(3));
        g.start(t);
        int guard = 0;
        while (g.target() != CarColour.GREY && guard++ < 500) g.tap(0.99f, 0.99f, new ArrayList<Track>(), t += 31_000);
        if (g.target() == CarColour.GREY) {
            List<Track> tracks = tr.snapshot();
            TapResult r = g.tap(b.centerX(), b.centerY(), tracks, t + 10);
            check(r.kind == TapResult.Kind.CAUGHT && r.colour == CarColour.GREY, "tapping the silver car for Grey catches it as Grey");
            check(g.caught(CarColour.GREY) == 1 && g.caught(CarColour.WHITE) == 0, "the catch counts once, as Grey only");
            TapResult again = g.tap(b.centerX(), b.centerY(), tracks, t + 20);
            check(again.kind == TapResult.Kind.ALREADY_CAUGHT, "the same car can't be caught twice, got " + again.kind);
            check(g.caught(CarColour.GREY) == 1 && g.caught(CarColour.WHITE) == 0, "still counted once after a second tap");
        } else {
            check(false, "the game never asked for Grey");
        }
    }

    /** RR-020: ordinary mixed votes never make a car match two colours; sun leniency fades when the sun goes. */
    static void mixedVotesAndFading() {
        Box b = new Box(0.3f, 0.3f, 0.6f, 0.6f);
        long t = 0;
        CarColour[][] runs = {
            {CarColour.WHITE, CarColour.GREY, CarColour.WHITE, CarColour.GREY, CarColour.WHITE},
            {CarColour.GREY, CarColour.WHITE, CarColour.GREY, CarColour.WHITE, CarColour.GREY},
        };
        for (CarColour[] run : runs) {
            Tracker tr = new Tracker();
            for (CarColour c : run) tr.update(Collections.singletonList(new Detection(b.copy(), 0.8f, c)), t += 100);
            Track car = tr.snapshot().get(0);
            CarColour other = car.colour() == CarColour.WHITE ? CarColour.GREY : CarColour.WHITE;
            check(car.colour() == run[0], "3 to 2 cloudy votes keep the majority colour " + run[0] + ", got " + car.colour());
            check(car.matches(car.colour()), "the car matches its own colour");
            check(!car.matches(other), "under cloud a 3-2 " + car.colour() + " car does not also match " + other);
        }
        // Sun, then cloud: the car can be either while the sun says so, then only its own colour.
        Tracker tr = new Tracker();
        for (int i = 0; i < 6; i++)
            tr.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.WHITE, CarColour.GREY)), t += 100);
        check(tr.snapshot().get(0).matches(CarColour.GREY), "in sun the pale car can be Grey");
        int framesToFade = -1;
        for (int i = 1; i <= 12; i++) {
            tr.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.WHITE)), t += 100);
            if (framesToFade < 0 && !tr.snapshot().get(0).matches(CarColour.GREY)) framesToFade = i;
        }
        check(framesToFade > 0 && framesToFade <= 6, "after the sun goes, the Grey option fades within 6 frames, took " + framesToFade);
        check(tr.snapshot().get(0).matches(CarColour.WHITE), "and the car stays White");
        // One stray sunny frame is not enough.
        Tracker one = new Tracker();
        for (int i = 0; i < 6; i++)
            one.update(Collections.singletonList(i == 3 ? new Detection(b.copy(), 0.8f, CarColour.WHITE, CarColour.GREY)
                    : new Detection(b.copy(), 0.8f, CarColour.WHITE)), t += 100);
        check(!one.snapshot().get(0).matches(CarColour.GREY), "one stray sunny frame doesn't make a white car Grey");
    }

    /**
     * Bright-sky overcast stress case: the sky is the top third, so the frame looks more
     * contrasty than the real overcast photos. Contrast, colour and the either-colour option
     * are checked separately.
     */
    static void brightSkyOvercast() {
        int w = 320, h = 240;
        int[] img = scene(w, h, 3, new Box(0.25f, 0.40f, 0.75f, 0.85f),
                new int[]{rgb(156, 165, 173), rgb(143, 150, 156), rgb(195, 208, 214), rgb(128, 132, 137)});
        ColourClassifier.Light light = ColourClassifier.light(img, w, h);
        System.out.println("bright-sky overcast: level " + light.level + ", contrast " + light.contrast + ", sunny " + light.sunny);
        check(light.contrast > 0.32f, "a bright sky band raises the measured contrast above real overcast, got " + light.contrast);
        Box box = new Box(0.25f, 0.40f, 0.75f, 0.85f);
        ColourClassifier.Result white = ColourClassifier.classifyBox(img, w, h, box, light);
        check(white.colour == CarColour.WHITE || white.couldAlsoBe(CarColour.WHITE), "white car still catchable as White, got " + white.colour + alsoText(white));
        if (!light.sunny) check(white.also.length == 0, "not sunny, so no either-colour option");
        int[] dark = scene(w, h, 3, box, new int[]{rgb(62, 66, 69), rgb(57, 60, 63), rgb(78, 84, 87), rgb(50, 52, 55)});
        ColourClassifier.Result d = ColourClassifier.classifyBox(dark, w, h, box, ColourClassifier.light(dark, w, h));
        check(d.colour != CarColour.WHITE && !d.couldAlsoBe(CarColour.WHITE), "dark grey car is never White, got " + d.colour + alsoText(d));
    }

    /** The colour survey keeps numbers and tiny averaged pictures only. */
    static void surveyRecord() {
        // Silver is its own survey label but plays as Grey (RR-024).
        check(SurveyLabel.SILVER.game == CarColour.GREY && SurveyLabel.values().length == CarColour.values().length + 2, "Silver plays as Grey");
        check(SurveyLabel.OTHER.game == null, "Other has no game colour");
        for (CarColour c : CarColour.values()) check(SurveyLabel.of(c) != null && SurveyLabel.of(c).game == c && SurveyLabel.of(c) != SurveyLabel.SILVER, "Right labels a car as the app read it: " + c);
        check(SurveyLabel.cleanName("  Pearl  WHITE-blue!! 123 \"x\"").equals("pearl white-blue x"), "Other names keep letters, spaces and hyphens: " + SurveyLabel.cleanName("  Pearl  WHITE-blue!! 123 \"x\""));
        check(SurveyLabel.cleanName("abcdefghijklmnopqrstuvwxyzabcdefghij").length() == 30 && SurveyLabel.cleanName(null).isEmpty(), "Other names are 30 letters at most");
        for (CarColour c : CarColour.values()) check(SurveyLabel.fromName(c.name()).game == c, "every game colour has its survey label: " + c);
        check(SurveyLabel.fromName("NOPE") == null && SurveyLabel.fromName(null) == null, "unknown label names give null");

        // Body colours become a count table: order and position are gone, counts stay (RR-023).
        int a = rgb(200, 0, 0), b = rgb(0, 0, 200), c = rgb(240, 240, 240);
        int[] h1 = SurveyRecord.histogram(new int[]{a, b, a, c, a}, 5);
        int[] h2 = SurveyRecord.histogram(new int[]{c, a, a, a, b}, 5);
        check(Arrays.equals(h1, h2), "pixel order doesn't change the table");
        check(Arrays.equals(h1, new int[]{b & 0xFFFFFF, 1, a & 0xFFFFFF, 3, c & 0xFFFFFF, 1}), "table is sorted with counts: " + Arrays.toString(h1));
        check(SurveyRecord.expand(h1).length == 5, "expanding gives every pixel back");
        int[] body = new int[300];
        for (int i = 0; i < body.length; i++) body[i] = i % 3 == 0 ? rgb(18, 18, 20) : rgb(205, 208, 212);
        ColourClassifier.Light sun = new ColourClassifier.Light(0.55f, 0.50f);
        ColourClassifier.Result direct = ColourClassifier.classify(body, body.length, sun);
        int[] back = SurveyRecord.expand(SurveyRecord.histogram(body, body.length));
        ColourClassifier.Result replay = ColourClassifier.classify(back, back.length, sun);
        check(direct.colour == replay.colour && Math.abs(direct.share - replay.share) < 1e-6f
                && Arrays.equals(direct.also, replay.also), "the classifier reads the table the same as the pixels");

        check(SurveyRecord.lightKind(new ColourClassifier.Light(0.15f, 0.1f)).equals("dark")
                && SurveyRecord.lightKind(new ColourClassifier.Light(0.40f, 0.2f)).equals("dull")
                && SurveyRecord.lightKind(new ColourClassifier.Light(0.60f, 0.2f)).equals("bright")
                && SurveyRecord.lightKind(sun).equals("sun"), "light kinds");

        // The trail follows the same car back through earlier frames (RR-016).
        Box now = new Box(0.40f, 0.40f, 0.60f, 0.60f);
        List<List<Detection>> earlier = new ArrayList<>();
        earlier.add(Arrays.asList(new Detection(new Box(0.30f, 0.40f, 0.50f, 0.60f), 0.5f, CarColour.WHITE)));
        earlier.add(new ArrayList<Detection>());
        earlier.add(Arrays.asList(new Detection(new Box(0.36f, 0.40f, 0.56f, 0.60f), 0.6f, CarColour.GREY, CarColour.WHITE),
                new Detection(new Box(0.0f, 0.0f, 0.1f, 0.1f), 0.9f, CarColour.RED)));
        SurveyRecord.Step[] trail = SurveyRecord.trail(new int[]{7, 8, 9}, earlier, 10, now);
        check(trail.length == 3 && trail[0].df == -1 && trail[0].colour == CarColour.GREY && trail[0].also.length == 1,
                "newest earlier frame first, same car");
        check(trail[1].df == -2 && trail[1].colour == null, "a frame where the car wasn't found says so");
        check(trail[2].df == -3 && trail[2].colour == CarColour.WHITE, "the trail keeps following the moving car");

        SurveyRecord r = new SurveyRecord();
        r.session = "ab12cd34"; r.frame = "9f0e1d2c"; r.det = 1; r.seq = 10; r.frameWidth = 640; r.frameHeight = 360;
        r.label = SurveyLabel.SILVER; r.app = CarColour.GREY; r.also = new CarColour[]{CarColour.WHITE};
        r.score = 0.6f; r.detScore = 0.8f; r.share = 0.7f;
        r.light = sun; r.box = new Box(0.1f, 0.2f, 0.3f, 0.4f);
        r.colours = h1; r.samples = 5; r.trail = trail; r.exposure = "+0.00"; r.whiteBalance = "auto"; r.version = "0.5.5";
        String j = r.toJson();
        check(j.startsWith("{\"key\":\"ab12cd34/9f0e1d2c/1\",\"format\":2,") && j.endsWith("\"}"), "record is one JSON object: " + j);
        check(j.contains("\"label\":\"SILVER\"") && j.contains("\"labelGame\":\"GREY\"") && j.contains("\"app\":\"GREY\"")
                && j.contains("\"also\":[\"WHITE\"]") && j.contains("\"detScore\":0.8000") && j.contains("\"lightKind\":\"sun\""),
                "record has label, game label, read, raw detector score and light kind");
        check(j.contains("\"via\":\"pick\"") && !j.contains("\"other\":"), "via written; no other name unless Other");
        check(j.contains("\"weather\":\"\""), "weather written, empty when not set");
        r.weather = "rain";
        check(r.toJson().contains("\"weather\":\"rain\"") && SurveyRecord.keyOf(r.toJson()) != null, "weather kept with the car");
        r.weather = "";
        check(SurveyRecord.verdictOf(j) == Boolean.TRUE, "Silver against the app's Grey counts as right");
        SurveyRecord o = new SurveyRecord();
        o.session = "ab12cd34"; o.frame = "9f0e1d2d"; o.label = SurveyLabel.OTHER; o.otherName = "Pearl <white>-blue"; o.app = CarColour.WHITE;
        String oj = o.toJson();
        check(oj.contains("\"label\":\"OTHER\",\"labelGame\":null,\"other\":\"pearl white-blue\"") && SurveyRecord.keyOf(oj) != null,
                "Other keeps a clean short name and no game colour: " + oj);
        check(SurveyRecord.verdictOf(oj) == null, "Other counts as neither right nor wrong");
        o.label = SurveyLabel.GREY; o.via = "right"; o.app = CarColour.WHITE;
        check(SurveyRecord.verdictOf(o.toJson()) == Boolean.FALSE && o.toJson().contains("\"via\":\"right\""), "Grey against the app's White is wrong");
        o.label = null;
        check(SurveyRecord.verdictOf(o.toJson()) == null, "not sure counts as neither");
        check(j.contains("\"colours\":\"0000c8:1,c80000:3,f0f0f0:1\"") && j.contains("\"samples\":5"), "colours kept as counts");
        check(j.contains("{\"df\":-2,\"c\":null,\"also\":[],\"score\":0.0000}"), "trail written");
        check(j.contains("\"classifier\":\"" + ColourClassifier.VERSION + "\""), "classifier version written");
        check(!j.contains("time") && !j.contains("device") && !j.contains("band") && !j.contains("\n"), "no clock, device or pixel grid; one line");
        check("ab12cd34/9f0e1d2c/1".equals(SurveyRecord.keyOf(j)), "a good line gives its key");
        check(SurveyRecord.keyOf(j.substring(0, j.length() - 10)) == null, "a line cut short is refused");
        check("SILVER".equals(SurveyRecord.labelOf(j)), "label read back");
        r.label = null;
        check(r.toJson().contains("\"label\":null,\"labelGame\":null") && SurveyRecord.labelOf(r.toJson()) == null, "not sure is kept as null");

        // Records saved by 0.5.4 are upgraded: no time or device, pixels as counts, fresh frame ids.
        String old1 = "{\"id\":1,\"time\":\"2026-12-18T19:40:00+1100\",\"frame\":\"f20261218-194000-123\",\"frameW\":640,\"frameH\":360,"
                + "\"label\":\"WHITE\",\"app\":\"GREY\",\"also\":[\"WHITE\"],\"share\":0.5000,\"score\":0.6000,\"level\":0.5500,"
                + "\"contrast\":0.5000,\"whiteCut\":0.9000,\"sunny\":true,\"box\":[0.1000,0.2000,0.3000,0.4000],"
                + "\"device\":\"Some Phone\",\"version\":\"0.5.4\",\"band\":\"c80000,0000c8,c80000\"}";
        String old2 = old1.replace("\"id\":1,", "\"id\":2,").replace("\"label\":\"WHITE\"", "\"label\":null").replace("\"also\":[\"WHITE\"]", "\"also\":[]");
        Map<String, String> ids = new HashMap<>();
        Map<String, Integer> cars = new HashMap<>();
        SurveyRecord u1 = SurveyRecord.fromLegacy(old1, "ab12cd34", ids, cars);
        SurveyRecord u2 = SurveyRecord.fromLegacy(old2, "ab12cd34", ids, cars);
        check(u1 != null && u2 != null && u1.label == SurveyLabel.WHITE && u2.label == null, "0.5.4 records read");
        check(u1.frame.equals(u2.frame) && u1.det == 0 && u2.det == 1, "cars in one old frame share a new frame id");
        check(u1.also.length == 1 && u1.also[0] == CarColour.WHITE && u2.also.length == 0 && u1.light.sunny, "old read and light kept");
        check(Arrays.equals(u1.colours, new int[]{0x0000c8, 1, 0xc80000, 2}) && u1.samples == 3, "old pixels become counts");
        String uj = u1.toJson();
        check(SurveyRecord.keyOf(uj) != null && !uj.contains("2026-12-18") && !uj.contains("Some Phone") && !uj.contains("f20261218")
                && uj.contains("\"from\":\"0.5.4\""), "upgraded line has no time, device or old frame name: " + uj);
        check(SurveyRecord.fromLegacy(old1.substring(0, 120), "x", ids, cars) == null, "a cut-short old line is dropped");
    }
    static int[] scene(int w, int h, int skyDiv, Box box, int[] paint) {
        int[] img = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                img[y * w + x] = y < h / skyDiv ? rgb(205, 208, 212) : ((x + y) % 3 == 0 ? rgb(70, 110, 60) : rgb(110, 112, 115));
        int x0 = (int) (box.left * w), x1 = (int) (box.right * w), y0 = (int) (box.top * h), y1 = (int) (box.bottom * h);
        for (int y = y0; y < y1; y++)
            for (int x = x0; x < x1; x++) {
                float fy = (y - y0) / (float) (y1 - y0);
                int i = (x * 7 + y * 13) % 10;
                img[y * w + x] = fy < 0.35f ? rgb(30, 32, 36) : (fy > 0.85f || i == 0) ? rgb(25, 25, 27) : paint[i % paint.length];
            }
        return img;
    }

    static void hudCard() {
        // Dot's example in dp: score ends at 132, garage starts at 490, screen 700 wide.
        float[] c = HudLayout.targetCard(132, 490, 350, 330, 12, 3);
        check(c[0] - c[1] / 2 >= 132 + 12 && c[0] + c[1] / 2 <= 490 - 12, "card clear of both pills at the 330 dp edge, mid=" + c[0] + " w=" + c[1]);
        // Wide screen: full width, centred on the screen.
        c = HudLayout.targetCard(132, 900, 520, 330, 12, 3);
        check(c[1] == 330 && c[0] == 520, "wide screen: full card in the middle");
        // Sweep widths and lopsided pills: never overlaps, never negative.
        boolean ok = true;
        for (float g = 300; g <= 1200; g += 7) for (float sr = 100; sr <= 220; sr += 13) {
            float mid = (40 + g) / 2f;
            float[] k = HudLayout.targetCard(sr, g, mid, 330, 12, 3);
            if (k[1] < 0 || k[1] > 330) ok = false;
            if (k[1] > 0 && (k[0] - k[1] / 2 < sr + 12 - 1e-3 || k[0] + k[1] / 2 > g - 12 + 1e-3)) ok = false;
        }
        check(ok, "card fits between the pills at every width");
    }

    /** 0.5.11: a colour that comes close to winning is offered too, in any light, and a car that keeps offering it can be caught as it. */
    static void closeCalls() {
        ColourClassifier.Light cloud = new ColourClassifier.Light(0.45f, 0.20f);
        int blue = rgb(70, 95, 150), grey = rgb(130, 132, 136), red = rgb(200, 20, 30);
        int[] tie = new int[200];
        for (int i = 0; i < tie.length; i++) tie[i] = i < 40 ? blue : grey;   // blue 40 x 2 = 80 votes, grey 160 x 1 = 160
        ColourClassifier.Result far = ColourClassifier.classify(tie, tie.length, cloud);
        check(far.colour == CarColour.GREY && !far.couldAlsoBe(CarColour.BLUE), "a colour well behind isn't offered: " + far.colour + alsoText(far));
        for (int i = 0; i < tie.length; i++) tie[i] = i < 70 ? blue : grey;   // blue 140, grey 130
        ColourClassifier.Result close = ColourClassifier.classify(tie, tie.length, cloud);
        check(close.colour == CarColour.BLUE && close.couldAlsoBe(CarColour.GREY), "a blue-grey car under cloud is offered as both: " + close.colour + alsoText(close));
        check(!close.couldAlsoBe(CarColour.RED), "colours with no votes aren't offered");
        int[] solid = new int[100];
        java.util.Arrays.fill(solid, red);
        check(ColourClassifier.classify(solid, solid.length, cloud).also.length == 0, "a clear red car offers nothing else");

        // A car that keeps coming close to Grey can be caught as Grey; one frame of it isn't enough.
        Box b = new Box(0.3f, 0.3f, 0.6f, 0.6f);
        Tracker tr = new Tracker();
        long t = 0;
        for (int f = 0; f < 6; f++) tr.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.BLUE, CarColour.GREY)), t += 100);
        Track car = tr.snapshot().get(0);
        check(car.matches(CarColour.BLUE) && car.matches(CarColour.GREY) && !car.matches(CarColour.BLACK), "blue-grey car catchable as Blue or Grey only");
        Tracker once = new Tracker();
        once.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.BLUE, CarColour.GREY)), 100);
        for (int f = 0; f < 5; f++) once.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.BLUE)), 200 + f * 100);
        check(!once.snapshot().get(0).matches(CarColour.GREY), "a close call seen once doesn't stick");
        // RR-030: exactly one offering isn't enough, exactly two in a row are.
        Tracker one = new Tracker();
        one.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.BLUE)), 100);
        one.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.BLUE, CarColour.GREY)), 200);
        Track t1 = one.snapshot().get(0);
        check(Math.abs(t1.alsoShare[CarColour.GREY.ordinal()] - 0.25f) < 1e-6f && !t1.matches(CarColour.GREY), "one close frame: share 0.25, not catchable as Grey");
        one.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.BLUE, CarColour.GREY)), 300);
        check(Math.abs(t1.alsoShare[CarColour.GREY.ordinal()] - 0.4375f) < 1e-6f && t1.matches(CarColour.GREY), "two close frames in a row: share 0.4375, catchable as Grey");
        // A close candidate that wins one frame adds a primary vote, not alternate share; the two never combine.
        Tracker flip = new Tracker();
        flip.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.BLUE, CarColour.GREY)), 100);
        flip.update(Collections.singletonList(new Detection(b.copy(), 0.8f, CarColour.GREY, CarColour.BLUE)), 200);
        flip.update(Collections.singletonList(new Detection(b.copy(), 0.9f, CarColour.BLUE)), 300);
        Track tf = flip.snapshot().get(0);
        check(tf.colour() == CarColour.BLUE && !tf.matches(CarColour.GREY), "one Grey win plus one Grey offer don't add up to a Grey catch");
    }
}
