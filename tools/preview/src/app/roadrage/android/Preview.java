package app.roadrage.android;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import app.roadrage.core.*;

/**
 * Renders the real game screen to PNG files on a desktop JVM, through a small AWT stand-in for
 * android.graphics, so the look can be checked without a phone. Not part of the app.
 */
public final class Preview implements GameView.State, GameView.Listener {
    final Object lock = new Object();
    final Game game = new Game(new Random(5));
    final Tracker tracker = new Tracker();
    List<Track> tracks = Collections.emptyList();
    DemoTraffic demo;
    int total = 23;

    public Object lock() { return lock; }
    public Game game() { return game; }
    public List<Track> tracks() { return tracks; }
    public DemoTraffic demo() { return demo; }
    public int collectionTotal() { return total; }
    public void onTapImage(float nx, float ny) {}
    public void onClosePressed() {}
    public void onCountdownTick(int s) {}
    public void onResultsChoice(boolean again) {}
    public void onConfirmChoice(boolean endTrip) {}

    static void save(android.view.View v, int w, int h, String name, File out) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Canvas c = new Canvas(img);
        c.drawColor(0xFF000000);
        v.drawForPreview(c);
        javax.imageio.ImageIO.write(img, "png", new File(out, name + ".png"));
    }

    void run(long t0, long until) {
        for (long t = t0; t <= until; t += 66) {
            SystemClock.NOW = t;
            synchronized (lock) {
                demo.step(t);
                for (Track tr : tracker.update(demo.detections(), t)) game.onSighting(tr, t);
                tracks = tracker.snapshot();
            }
        }
    }

    Track findTarget() {
        for (Track t : tracks) if (t.isConfirmed() && !t.caught && (t.colour() == game.target() || t.golden)) return t;
        return null;
    }

    public static void main(String[] a) throws Exception {
        File out = new File(a.length > 0 ? a[0] : "preview-out");
        out.mkdirs();
        // A common 20:9 phone in landscape; -Dpreview.size=1920x1080 renders store screenshots instead.
        String[] size = System.getProperty("preview.size", "2400x1080").split("x");
        int w = Integer.parseInt(size[0]), h = Integer.parseInt(size[1]);
        Context.DENSITY = 2.75f;
        Preview p = new Preview();
        p.demo = new DemoTraffic();
        GameView v = new GameView(new Context());
        v.setState(p, p);
        // A punch-hole camera on the left; -Dpreview.inset=0 leaves it out.
        Ui.PREVIEW_INSETS = new int[]{Integer.getInteger("preview.inset", 110), 0, 0, 0};
        v.onApplyWindowInsets(new android.view.WindowInsets());
        v.setSizeForPreview(w, h);
        SystemClock.NOW = 100_000;
        synchronized (p.lock) { p.game.start(100_000); }
        p.run(100_000, 104_000);
        v.showMessage("Tap the middle of a car that matches the colour", 4000);
        save(v, w, h, "1-play", out);

        // A catch, mid-animation.
        for (int i = 0; i < 40 && p.findTarget() == null; i++) p.run(SystemClock.NOW + 66, SystemClock.NOW + 1000);
        Track t = p.findTarget();
        if (t != null) {
            TapResult r;
            synchronized (p.lock) { r = p.game.tap(t.box.centerX(), t.box.centerY(), p.tracks, SystemClock.NOW); }
            v.addCapture(r.track, r.golden ? null : r.colour, r.points, t.box.centerX(), t.box.centerY());
            v.showMessage("Caught a " + (r.colour == null ? "golden" : r.colour.label.toLowerCase()) + " car!", 2500);
            if (!r.newBadges.isEmpty()) v.showBadge(r.newBadges.get(0));
            long caughtAt = SystemClock.NOW;
            SystemClock.NOW = caughtAt + 180; save(v, w, h, "2-catch-a", out);
            SystemClock.NOW = caughtAt + 600; save(v, w, h, "2-catch-b", out);
            SystemClock.NOW = caughtAt + 1100; save(v, w, h, "2-catch-c", out);
        }
        // Golden car and a streak.
        p.run(SystemClock.NOW + 66, SystemClock.NOW + 3000);
        synchronized (p.lock) {
            for (Track tr : p.tracks) if (tr.isConfirmed() && !tr.caught) { tr.golden = true; break; }
        }
        save(v, w, h, "3-golden", out);
        // Last seconds of a round.
        long left;
        synchronized (p.lock) { left = p.game.msLeft(SystemClock.NOW); }
        long hurryAt = SystemClock.NOW + left - 3_300;
        p.run(SystemClock.NOW + 66, hurryAt - 400);
        SystemClock.NOW = hurryAt;
        save(v, w, h, "4-hurry", out);
        v.showConfirm();
        SystemClock.NOW += 600;
        save(v, w, h, "4b-confirm", out);
        v.hideConfirm();
        Ui.PREVIEW_CALM = true;
        GameView vc = new GameView(new Context());
        vc.setState(p, p);
        vc.setSizeForPreview(w, h);
        save(vc, w, h, "4c-calm", out);
        Ui.PREVIEW_CALM = false;

        // End of the trip.
        GameView.Results res = new GameView.Results();
        synchronized (p.lock) { res.score = p.game.score(); res.catches = p.game.catches(); res.bestStreak = p.game.bestStreak(); res.badges.addAll(p.game.badges()); }
        res.bestScore = res.score; res.record = true;
        long endAt = SystemClock.NOW;
        v.showResults(res);
        SystemClock.NOW = endAt + 2500;
        save(v, w, h, "6-results", out);

        // A narrower 16:9 phone with no cutout.
        Ui.PREVIEW_INSETS = new int[]{0, 0, 0, 0};
        v.onApplyWindowInsets(new android.view.WindowInsets());
        Context.DENSITY = 2.0f;
        GameView v2 = new GameView(new Context());
        v2.setState(p, p);
        v2.setSizeForPreview(1280, 720);
        save(v2, 1280, 720, "5-small-phone", out);
        v2.showResults(res);
        SystemClock.NOW += 2500;
        save(v2, 1280, 720, "7-results-small", out);
 
        // The menu on both phones.
        Context.DENSITY = 2.75f;
        Ui.PREVIEW_INSETS = new int[]{110, 0, 0, 0};
        MenuView m = new MenuView(new Context());
        m.onApplyWindowInsets(new android.view.WindowInsets());
        m.setStats(125, 23, true);
        m.setSizeForPreview(w, h);
        SystemClock.NOW += 1000; m.drawForPreview(new Canvas(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)));
        SystemClock.NOW += 1500;
        save(m, w, h, "8-menu", out);
        Context.DENSITY = 2.0f;
        Ui.PREVIEW_INSETS = new int[]{0, 0, 0, 0};
        MenuView m2 = new MenuView(new Context());
        m2.onApplyWindowInsets(new android.view.WindowInsets());
        m2.setStats(0, 0, false);
        m2.setSizeForPreview(1280, 720);
        SystemClock.NOW += 100; m2.drawForPreview(new Canvas(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)));
        SystemClock.NOW += 2000;
        save(m2, 1280, 720, "9-menu-small", out);

        // The garage, whole length.
        Context.DENSITY = 2.75f;
        GarageView g = new GarageView(new Context());
        GarageView.Data d = new GarageView.Data();
        int[] counts = {9, 7, 5, 2, 3, 0, 1, 0, 0, 0};
        System.arraycopy(counts, 0, d.counts, 0, Math.min(counts.length, d.counts.length));
        d.badges[0] = true; d.badges[1] = true; d.badges[5] = true;
        d.total = 27; d.best = 125;
        g.setData(d);
        int gh = g.measureForPreview(w - 110);
        g.setSizeForPreview(w - 110, gh);
        BufferedImage gi = new BufferedImage(w - 110, gh, BufferedImage.TYPE_INT_ARGB);
        Canvas gc = new Canvas(gi);
        gc.drawColor(0xFF0B1626);
        g.drawForPreview(gc);
        javax.imageio.ImageIO.write(gi, "png", new File(out, "10-garage.png"));
        System.out.println("Rendered to " + out.getAbsolutePath());
    }
}
