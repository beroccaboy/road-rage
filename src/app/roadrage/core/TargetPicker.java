package app.roadrage.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;

/**
 * Picks the next colour to hunt for. It prefers colours seen in the last minute and a half,
 * so the target is likely to be nearby, and never repeats the colour just played.
 */
public final class TargetPicker {
    public static final long WINDOW_MS = 90_000L;
    private static final CarColour[] COMMON = {
            CarColour.WHITE, CarColour.GREY, CarColour.BLACK, CarColour.RED, CarColour.BLUE};

    private final Deque<long[]> recent = new ArrayDeque<>(); // {time, colour ordinal}
    private final Random random;

    public TargetPicker(Random random) { this.random = random; }

    public void addSighting(CarColour c, long now) {
        recent.addLast(new long[]{now, c.ordinal()});
        prune(now);
    }

    private void prune(long now) {
        while (!recent.isEmpty() && now - recent.peekFirst()[0] > WINDOW_MS) recent.removeFirst();
    }

    public int recentCount(CarColour c, long now) {
        prune(now);
        int n = 0;
        for (long[] s : recent) if (s[1] == c.ordinal()) n++;
        return n;
    }

    public CarColour pick(CarColour previous, long now) {
        prune(now);
        CarColour[] all = CarColour.values();
        double[] weights = new double[all.length];
        double total = 0;
        for (CarColour c : all) {
            if (c == previous) continue;
            int n = recentCount(c, now);
            // Square root keeps rarer colours in play without making them the usual pick.
            double w = Math.sqrt(n);
            weights[c.ordinal()] = w;
            total += w;
        }
        if (total == 0) {
            for (CarColour c : COMMON) {
                if (c == previous) continue;
                weights[c.ordinal()] = 1;
                total += 1;
            }
        }
        double r = random.nextDouble() * total;
        for (CarColour c : all) {
            r -= weights[c.ordinal()];
            if (weights[c.ordinal()] > 0 && r < 0) return c;
        }
        for (int i = all.length - 1; i >= 0; i--) if (weights[i] > 0) return all[i];
        return CarColour.WHITE;
    }
}
