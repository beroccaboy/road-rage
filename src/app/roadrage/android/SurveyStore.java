package app.roadrage.android;

import android.content.Context;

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
 * records.jsonl, and nothing else. No pictures are written (RR-023). Every change rewrites the
 * whole file through a temporary file, so the file and the count shown never disagree (RR-025).
 * Call everything here off the main thread.
 */
final class SurveyStore {
    private final File dir;
    private final File records;
    private final File cache;
    private final Map<String, String> lines = new LinkedHashMap<>();
    private boolean loaded;

    SurveyStore(Context context) {
        dir = new File(context.getFilesDir(), "survey");
        records = new File(dir, "records.jsonl");
        cache = new File(context.getCacheDir(), "survey-out");
    }

    /**
     * Reads the saved records once. Lines from 0.5.4 are upgraded (no time, no device, colours
     * as counts), pictures 0.5.4 saved are deleted, and lines that are cut short are dropped.
     */
    synchronized void load(String session) throws IOException {
        if (loaded) return;
        dir.mkdirs();
        boolean rewrite = false;
        if (records.exists()) {
            Map<String, String> frameIds = new HashMap<>();
            Map<String, Integer> carsInFrame = new HashMap<>();
            BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(records), "UTF-8"));
            try {
                String line;
                while ((line = in.readLine()) != null) {
                    String key = SurveyRecord.keyOf(line);
                    if (key != null) { lines.put(key, line); continue; }
                    rewrite = true;
                    SurveyRecord old = SurveyRecord.fromLegacy(line, session, frameIds, carsInFrame);
                    if (old != null) lines.put(old.key(), old.toJson());
                }
            } finally {
                in.close();
            }
        }
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (!f.getName().equals(records.getName())) { f.delete(); }
        if (rewrite) writeAll();
        loaded = true;
    }

    synchronized int count() { return lines.size(); }

    /** Saves a car, or replaces the label if this car in this frame was labelled already. */
    synchronized void save(SurveyRecord r) throws IOException {
        String key = r.key();
        String before = lines.put(key, r.toJson());
        try {
            writeAll();
        } catch (IOException e) {
            if (before == null) lines.remove(key); else lines.put(key, before);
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

    private void writeAll() throws IOException {
        dir.mkdirs();
        File tmp = new File(dir, "records.tmp");
        FileOutputStream os = new FileOutputStream(tmp);
        try {
            Writer w = new OutputStreamWriter(os, "UTF-8");
            for (String line : lines.values()) { w.write(line); w.write('\n'); }
            w.flush();
            os.getFD().sync();
        } finally {
            os.close();
        }
        if (!tmp.renameTo(records)) { tmp.delete(); throw new IOException("Couldn't replace the records file"); }
        int onDisk = 0;
        BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(records), "UTF-8"));
        try { String line; while ((line = in.readLine()) != null) if (SurveyRecord.keyOf(line) != null) onDisk++; } finally { in.close(); }
        if (onDisk != lines.size()) throw new IOException("Saved " + onDisk + " records, expected " + lines.size());
    }

    /** Packs the records, and a note on what they hold, into one zip in the cache, ready to share. */
    synchronized File zip() throws IOException {
        cache.mkdirs();
        File[] old = cache.listFiles();
        if (old != null) for (File o : old) o.delete();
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
                    + "app/also/share/score: the app's read. detScore: the detector's own confidence.\n"
                    + "colours: body pixels the classifier sampled, as rrggbb:count, no positions. trail: the read in earlier frames.\n"
                    + "No pictures, clock times or device details.\n");
            w.flush();
            zip.closeEntry();
        } finally {
            zip.close();
        }
        return out;
    }

    synchronized void clear() {
        lines.clear();
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
        File[] out = cache.listFiles();
        if (out != null) for (File f : out) f.delete();
    }
}
