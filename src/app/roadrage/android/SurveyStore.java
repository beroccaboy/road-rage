package app.roadrage.android;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import app.roadrage.core.SurveyLabel;
import app.roadrage.core.SurveyRecord;

/**
 * Keeps survey results in the app's own storage: one line of numbers per labelled car in
 * records.jsonl, and nothing else. No pictures are written (RR-023).
 *
 * The file on disk is the truth (RR-025). Nothing can be saved, sent or cleared until it has been
 * read in full. Every save writes a temporary file, checks it, then swaps it in; if anything goes
 * wrong part way, the list in memory is read back from whatever the file now holds.
 * Plain Java with no Android calls, so it is tested on a computer. Call it off the main thread.
 */
final class SurveyStore {
    private final File dir;
    private final File records;
    private final File cache;
    private Map<String, String> lines = new LinkedHashMap<>();
    private boolean loaded;
    /** For tests: make the next write fail before or after the swap. */
    boolean failBeforeSwap, failAfterSwap, failListing;

    SurveyStore(File filesDir, File cacheDir) {
        dir = new File(filesDir, "survey");
        records = new File(dir, "records.jsonl");
        cache = new File(cacheDir, "survey-out");
    }

    /** What load had to leave behind: files it couldn't delete. Zero means everything old is gone. */
    static final class LoadResult {
        final int upgraded, dropped, notDeleted;
        LoadResult(int upgraded, int dropped, int notDeleted) { this.upgraded = upgraded; this.dropped = dropped; this.notDeleted = notDeleted; }
    }

    /**
     * Reads the saved records. Lines from 0.5.4 are upgraded (no time, no device, colours as
     * counts). Everything else is deleted: 0.5.4 pictures in the survey folder and any zip left in
     * the outbox, which from 0.5.4 could hold pictures. Saving is allowed only after this succeeds.
     */
    synchronized LoadResult load(String session) throws IOException {
        loaded = false;
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Couldn't make the survey folder");
        // Clean up first, so old pictures go even if the records can't be read (CP14 review).
        int notDeleted = 0;
        for (File f : list(dir)) if (!f.getName().equals(records.getName()) && !delete(f)) notDeleted++;
        notDeleted += emptyOutbox();
        Map<String, String> read = new LinkedHashMap<>();
        int upgraded = 0, dropped = 0;
        if (records.exists()) {
            Map<String, String> frameIds = new HashMap<>();
            Map<String, Integer> carsInFrame = new HashMap<>();
            BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(records), "UTF-8"));
            try {
                String line;
                while ((line = in.readLine()) != null) {
                    String key = SurveyRecord.keyOf(line);
                    if (key != null) { read.put(key, line); continue; }
                    SurveyRecord old = SurveyRecord.fromLegacy(line, session, frameIds, carsInFrame);
                    if (old != null) { read.put(old.key(), old.toJson()); upgraded++; }
                    else if (!line.trim().isEmpty()) dropped++;
                }
            } finally {
                in.close();
            }
        }
        if (upgraded > 0 || dropped > 0) write(read);
        lines = read;
        loaded = true;
        return new LoadResult(upgraded, dropped, notDeleted);
    }

    synchronized boolean isLoaded() { return loaded; }

    synchronized int count() { return lines.size(); }

    /** Saves a car, or replaces the label if this car in this frame was labelled already. */
    synchronized void save(SurveyRecord r) throws IOException {
        requireLoaded();
        Map<String, String> next = new LinkedHashMap<>(lines);
        next.put(r.key(), r.toJson());
        try {
            write(next);
            lines = next;
        } catch (IOException e) {
            reconcile();
            throw e;
        }
    }

    /** "12 cars: 4 White, 3 Silver, 1 not sure" for the screen before sending. */
    synchronized String summary() {
        int[] per = new int[SurveyLabel.values().length];
        int unsure = 0;
        for (String line : lines.values()) {
            SurveyLabel l = SurveyLabel.fromName(SurveyRecord.labelOf(line));
            if (l == null) unsure++; else per[l.ordinal()]++;
        }
        StringBuilder b = new StringBuilder();
        b.append(lines.size()).append(lines.size() == 1 ? " car" : " cars");
        String sep = ": ";
        for (SurveyLabel l : SurveyLabel.values()) if (per[l.ordinal()] > 0) { b.append(sep).append(per[l.ordinal()]).append(' ').append(l.label); sep = ", "; }
        if (unsure > 0) b.append(sep).append(unsure).append(" not sure");
        return b.toString();
    }

    /** How often the app was right and wrong, by the tester's word: {right, wrong}. Not sure and Other count in neither. */
    synchronized int[] tally() {
        int right = 0, wrong = 0;
        for (String line : lines.values()) {
            Boolean v = SurveyRecord.verdictOf(line);
            if (v == null) continue;
            if (v) right++; else wrong++;
        }
        return new int[]{right, wrong};
    }

    /** Writes the lines to a temporary file, checks it, then swaps it in for the records file. */
    private void write(Map<String, String> next) throws IOException {
        File tmp = new File(dir, "records.tmp");
        FileOutputStream os = new FileOutputStream(tmp);
        try {
            Writer w = new OutputStreamWriter(os, "UTF-8");
            for (String line : next.values()) { w.write(line); w.write('\n'); }
            w.flush();
            os.getFD().sync();
        } finally {
            os.close();
        }
        if (countGood(tmp) != next.size() || failBeforeSwap) { tmp.delete(); failBeforeSwap = false; throw new IOException("The new records file didn't check out"); }
        if (!tmp.renameTo(records)) { tmp.delete(); throw new IOException("Couldn't replace the records file"); }
        if (countGood(records) != next.size() || failAfterSwap) { failAfterSwap = false; throw new IOException("The records file didn't check out after saving"); }
    }

    /** After a write that may or may not have landed, the list in memory becomes whatever the file holds. */
    private void reconcile() {
        Map<String, String> fromDisk = new LinkedHashMap<>();
        try {
            if (records.exists()) {
                BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(records), "UTF-8"));
                try {
                    String line;
                    while ((line = in.readLine()) != null) {
                        String key = SurveyRecord.keyOf(line);
                        if (key != null) fromDisk.put(key, line);
                    }
                } finally {
                    in.close();
                }
            }
            lines = fromDisk;
        } catch (IOException e) {
            loaded = false; // can't tell what's saved: stop saving until the survey is reopened
        }
    }

    private static int countGood(File f) throws IOException {
        int n = 0;
        BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        try { String line; while ((line = in.readLine()) != null) if (SurveyRecord.keyOf(line) != null) n++; } finally { in.close(); }
        return n;
    }

    /** Packs the saved records, and a note on what they hold, into one zip in the outbox, ready to share. */
    synchronized File zip() throws IOException {
        requireLoaded();
        if (!cache.isDirectory() && !cache.mkdirs()) throw new IOException("Couldn't make the outbox");
        if (emptyOutbox() > 0) throw new IOException("Couldn't empty the outbox");
        File out = new File(cache, "RoadRage-survey-" + lines.size() + "cars.zip");
        ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out));
        try {
            Writer w = new OutputStreamWriter(zip, "UTF-8");
            zip.putNextEntry(new ZipEntry("survey/records.jsonl"));
            for (String line : lines.values()) { w.write(line); w.write('\n'); }
            w.flush();
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("survey/README.txt"));
            w.write("RR Colour Survey records, format " + SurveyRecord.FORMAT + ". One JSON line per labelled car.\n"
                    + "label: what the tester said (SILVER kept apart; labelGame is the game colour it counts as). null = not sure.\n"
                    + "OTHER: a colour that fits none (labelGame null); other is the tester's short name for it.\n"
                    + "weather: set by the tester for the run (sunny, cloudy, rain, dusk, night, carpark; empty = not set).\n"
                    + "via: right = one-tap Yes to the app's main read (or Yes, Silver for a Grey read); pick = chose a colour after seeing the read;\n"
                    + "  blind = chose a colour before seeing the read (every 8th tapped car). Missing before 0.5.8.\n"
                    + "  In 0.5.8 and 0.5.9, right could save the main read when the question also offered an alternate: analyse those apart.\n"
                    + "app/also/share/score: the app's read. detScore: the detector's own confidence.\n"
                    + "colours: body pixels the classifier sampled, as rrggbb:count, no positions. trail: the read in earlier frames.\n"
                    + "from 0.5.4: upgraded from the first survey; its Grey may include Silver.\n"
                    + "No pictures, clock times or device details.\n");
            w.flush();
            zip.closeEntry();
        } finally {
            zip.close();
        }
        return out;
    }

    /** Deletes every saved car and the outbox. True only if all of it is gone. */
    synchronized boolean clear() {
        boolean ok = true;
        try {
            for (File f : list(dir)) ok &= delete(f);
            ok &= emptyOutbox() == 0;
        } catch (IOException e) {
            ok = false;
        }
        reconcile();
        return ok && lines.isEmpty() && !records.exists();
    }

    /** Deletes everything in the outbox; returns how many things couldn't be deleted. */
    private int emptyOutbox() throws IOException {
        int failed = 0;
        for (File o : list(cache)) if (!delete(o)) failed++;
        return failed;
    }

    /**
     * Lists a folder. A folder that doesn't exist is empty; one that exists but can't be listed
     * is an error, never taken as empty (CP14 review).
     */
    File[] list(File d) throws IOException {
        if (!d.exists()) return new File[0];
        File[] files = failListing ? null : d.listFiles();
        if (files == null) throw new IOException("Couldn't look in " + d.getName());
        return files;
    }

    private static boolean delete(File f) {
        return f.delete() || !f.exists();
    }

    private void requireLoaded() throws IOException {
        if (!loaded) throw new IOException("The saved cars haven't been read yet");
    }
}
