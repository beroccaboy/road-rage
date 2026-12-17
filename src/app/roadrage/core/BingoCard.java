package app.roadrage.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** A 3 by 3 card of colours for the trip. Catching a colour on the card marks it; lines score a bonus. */
public final class BingoCard {
    public static final int LINE_BONUS = 15;
    public static final int FULL_BONUS = 50;
    private static final int[][] LINES = {
            {0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}};

    private final CarColour[] cells = new CarColour[9];
    private final boolean[] marked = new boolean[9];
    private final boolean[] lineDone = new boolean[LINES.length];
    private boolean full;

    public BingoCard(Random random) {
        List<CarColour> all = new ArrayList<>();
        Collections.addAll(all, CarColour.values());
        Collections.shuffle(all, random);
        for (int i = 0; i < 9; i++) cells[i] = all.get(i);
    }

    public CarColour cell(int i) { return cells[i]; }
    public boolean isMarked(int i) { return marked[i]; }
    public boolean isFull() { return full; }

    /** Result of marking a colour: how many lines it finished and whether the card is now full. */
    public static final class Mark {
        public final boolean onCard;
        public final int newLines;
        public final boolean nowFull;
        Mark(boolean onCard, int newLines, boolean nowFull) { this.onCard = onCard; this.newLines = newLines; this.nowFull = nowFull; }
        public int bonus() { return newLines * LINE_BONUS + (nowFull ? FULL_BONUS : 0); }
    }

    public Mark mark(CarColour c) {
        int index = -1;
        for (int i = 0; i < 9; i++) if (cells[i] == c && !marked[i]) { index = i; break; }
        if (index < 0) return new Mark(false, 0, false);
        marked[index] = true;
        int lines = 0;
        for (int l = 0; l < LINES.length; l++) {
            if (lineDone[l]) continue;
            int[] line = LINES[l];
            if (marked[line[0]] && marked[line[1]] && marked[line[2]]) { lineDone[l] = true; lines++; }
        }
        boolean nowFull = false;
        if (!full) {
            boolean all = true;
            for (boolean m : marked) all &= m;
            if (all) { full = true; nowFull = true; }
        }
        return new Mark(true, lines, nowFull);
    }

    public int linesDone() {
        int n = 0;
        for (boolean d : lineDone) if (d) n++;
        return n;
    }
}
