package app.roadrage.android;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import app.roadrage.core.Box;
import app.roadrage.core.CarColour;
import app.roadrage.core.ColourClassifier;
import app.roadrage.core.SurveyLabel;
import app.roadrage.core.SurveyRecord;

/** Survey storage on synthetic files: upgrade cleanup, failed reads and writes, relaunch, clear (RR-023, RR-025). */
public final class SurveyStoreTest {
    static int failed, passed;
    static void check(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    public static void main(String[] args) throws Exception {
        upgradeCleansBothFolders();
        nothingBeforeLoad();
        failedRead();
        failedWrites();
        relaunchAndRelabel();
        clearReportsWhatsLeft();
        cleanupEvenIfReadFails();
        unlistableFolder();
        tallyAndOther();
        bigSession();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static File[] fresh(String name) throws IOException {
        File root = Files.createTempDirectory("survey-" + name).toFile();
        File files = new File(root, "files"), cache = new File(root, "cache");
        files.mkdirs(); cache.mkdirs();
        return new File[]{files, cache};
    }

    static void write(File f, String text) throws IOException {
        f.getParentFile().mkdirs();
        FileOutputStream os = new FileOutputStream(f);
        try { os.write(text.getBytes(StandardCharsets.UTF_8)); } finally { os.close(); }
    }

    static List<String> lines(File f) throws IOException {
        return f.exists() ? Files.readAllLines(f.toPath(), StandardCharsets.UTF_8) : new ArrayList<String>();
    }

    static SurveyRecord car(String frame, int det, SurveyLabel label) {
        SurveyRecord r = new SurveyRecord();
        r.session = "ab12cd34"; r.frame = frame; r.det = det; r.seq = 3;
        r.label = label; r.app = CarColour.GREY; r.light = new ColourClassifier.Light(0.5f, 0.2f);
        r.box = new Box(0.1f, 0.1f, 0.4f, 0.4f);
        r.colours = SurveyRecord.histogram(new int[]{0xFFC8C8C8, 0xFFC8C8C8, 0xFF101010}, 3); r.samples = 3;
        return r;
    }

    static final String OLD = "{\"id\":1,\"time\":\"2026-12-18T19:40:00+1100\",\"frame\":\"f20261218-194000-123\",\"frameW\":640,\"frameH\":360,"
            + "\"label\":\"WHITE\",\"app\":\"GREY\",\"also\":[],\"share\":0.5000,\"score\":0.6000,\"level\":0.5500,"
            + "\"contrast\":0.2000,\"whiteCut\":0.8000,\"sunny\":false,\"box\":[0.1000,0.2000,0.3000,0.4000],"
            + "\"device\":\"Some Phone\",\"version\":\"0.5.4\",\"band\":\"c80000,0000c8\"}";

    static void upgradeCleansBothFolders() throws Exception {
        File[] d = fresh("upgrade");
        File survey = new File(d[0], "survey"), outbox = new File(d[1], "survey-out");
        write(new File(survey, "records.jsonl"), OLD + "\n" + OLD.substring(0, 90) + "\n");
        write(new File(survey, "f20261218-194000-123.png"), "png");
        write(new File(survey, "c00001.png"), "png");
        write(new File(outbox, "RoadRage-survey-20261218-1940-1cars.zip"), "old zip with pictures");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        SurveyStore.LoadResult r = s.load("ab12cd34");
        check(r.upgraded == 1 && r.dropped == 1 && r.notDeleted == 0, "one old record upgraded, one cut line dropped, nothing left behind");
        check(Arrays.equals(survey.list(), new String[]{"records.jsonl"}), "only the records file is left: " + Arrays.toString(survey.list()));
        String[] left = outbox.list();
        check(left == null || left.length == 0, "the old zip in the outbox is gone");
        List<String> l = lines(new File(survey, "records.jsonl"));
        check(l.size() == 1 && SurveyRecord.keyOf(l.get(0)) != null && !l.get(0).contains("Some Phone") && !l.get(0).contains("2026-12-18"),
                "the file now holds the upgraded record only");
        check(s.count() == 1, "count matches the file");

        File[] d2 = fresh("stuck");
        File stuck = new File(new File(d2[1], "survey-out"), "stuck");
        write(new File(stuck, "inside.png"), "png"); // a folder with something in it can't be deleted
        SurveyStore.LoadResult r2 = new SurveyStore(d2[0], d2[1]).load("x");
        check(r2.notDeleted == 1, "a file that can't be deleted is reported");
    }

    static void nothingBeforeLoad() throws Exception {
        File[] d = fresh("noload");
        write(new File(d[0], "survey/records.jsonl"), car("f1", 0, SurveyLabel.WHITE).toJson() + "\n");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        boolean refused = false;
        try { s.save(car("f2", 0, SurveyLabel.RED)); } catch (IOException e) { refused = true; }
        check(refused, "no saving before the records are read");
        refused = false;
        try { s.zip(); } catch (IOException e) { refused = true; }
        check(refused, "no sending before the records are read");
        check(lines(new File(d[0], "survey/records.jsonl")).size() == 1, "the file is untouched");
    }

    static void failedRead() throws Exception {
        File[] d = fresh("badread");
        File records = new File(d[0], "survey/records.jsonl");
        records.mkdirs(); // a folder where the file should be: reading fails
        SurveyStore s = new SurveyStore(d[0], d[1]);
        boolean threw = false;
        try { s.load("x"); } catch (IOException e) { threw = true; }
        check(threw && !s.isLoaded(), "a failed read leaves the store closed");
        boolean refused = false;
        try { s.save(car("f1", 0, SurveyLabel.WHITE)); } catch (IOException e) { refused = true; }
        check(refused && records.isDirectory(), "and nothing is written over what was there");
    }

    static void failedWrites() throws Exception {
        File[] d = fresh("badwrite");
        File records = new File(d[0], "survey/records.jsonl");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        s.load("x");
        s.save(car("f1", 0, SurveyLabel.WHITE));
        s.failBeforeSwap = true;
        boolean threw = false;
        try { s.save(car("f1", 1, SurveyLabel.SILVER)); } catch (IOException e) { threw = true; }
        check(threw && s.count() == 1 && lines(records).size() == 1, "a write that fails its check changes nothing");
        s.failAfterSwap = true;
        threw = false;
        try { s.save(car("f1", 2, SurveyLabel.GREY)); } catch (IOException e) { threw = true; }
        check(threw && s.count() == lines(records).size() && s.count() == 2, "after an unsure write the count follows the file");
        check(!new File(d[0], "survey/records.tmp").exists(), "no temporary file left");
    }

    static void relaunchAndRelabel() throws Exception {
        File[] d = fresh("relaunch");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        s.load("x");
        s.save(car("f1", 0, SurveyLabel.WHITE));
        s.save(car("f1", 1, SurveyLabel.BLUE));
        s.save(car("f1", 0, SurveyLabel.SILVER)); // tester changed their mind
        check(s.count() == 2, "relabelling replaces the record");
        SurveyStore again = new SurveyStore(d[0], d[1]);
        again.load("y");
        check(again.count() == 2 && again.summary().equals("2 cars: 1 Silver, 1 Blue"), "relaunch reads the same cars: " + again.summary());
        File zip = again.zip();
        List<String> names = new ArrayList<>();
        ZipFile z = new ZipFile(zip);
        try { for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) names.add(e.nextElement().getName()); } finally { z.close(); }
        check(names.equals(Arrays.asList("survey/records.jsonl", "survey/README.txt")), "the zip holds the records and the note only: " + names);
        check(zip.getName().equals("RoadRage-survey-2cars.zip"), "zip name has no clock time");
    }

    static void clearReportsWhatsLeft() throws Exception {
        File[] d = fresh("clear");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        s.load("x");
        s.save(car("f1", 0, SurveyLabel.WHITE));
        File stuck = new File(new File(d[1], "survey-out"), "stuck");
        write(new File(stuck, "inside"), "x");
        check(!s.clear(), "clear says so when something couldn't be deleted");
        new File(stuck, "inside").delete();
        check(s.clear() && s.count() == 0 && !new File(d[0], "survey/records.jsonl").exists(), "clear reports success only when it's all gone");
    }

    static void cleanupEvenIfReadFails() throws Exception {
        File[] d = fresh("cleanfirst");
        new File(d[0], "survey/records.jsonl").mkdirs(); // the records can't be read
        write(new File(d[0], "survey/car-0001.png"), "png");
        File outbox = new File(d[1], "survey-out");
        write(new File(outbox, "RoadRage-survey-1cars.zip"), "zip");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        boolean threw = false;
        try { s.load("x"); } catch (IOException e) { threw = true; }
        check(threw && !s.isLoaded(), "unreadable records still stop the store");
        check(!new File(d[0], "survey/car-0001.png").exists(), "old pictures go even when the records can't be read");
        String[] left = outbox.list();
        check(left == null || left.length == 0, "the old outbox zip goes too");
    }

    static void unlistableFolder() throws Exception {
        File[] d = fresh("nolist");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        s.failListing = true;
        boolean threw = false;
        try { s.load("x"); } catch (IOException e) { threw = true; }
        check(threw && !s.isLoaded(), "a folder that can't be listed is an error, not empty");
        s.failListing = false;
        s.load("x");
        s.save(car("f1", 0, SurveyLabel.WHITE));
        s.failListing = true;
        check(!s.clear(), "clear says so when it can't look in a folder");
        boolean refused = false;
        try { s.zip(); } catch (IOException e) { refused = true; }
        check(refused, "no zip when the outbox can't be checked");
        s.failListing = false;
    }

    static void tallyAndOther() throws Exception {
        File[] d = fresh("tally");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        s.load("x");
        s.save(car("f1", 0, SurveyLabel.GREY));            // app read Grey: right
        s.save(car("f2", 0, SurveyLabel.SILVER));          // Silver plays as Grey: right
        s.save(car("f3", 0, SurveyLabel.WHITE));           // wrong
        SurveyRecord other = car("f4", 0, SurveyLabel.OTHER);
        other.otherName = "pearl white-blue";
        s.save(other);                                     // neither
        s.save(car("f5", 0, null));                        // not sure: neither
        int[] t = s.tally();
        check(t[0] == 2 && t[1] == 1, "tally: 2 right, 1 wrong, got " + t[0] + "/" + t[1]);
        check(s.summary().equals("5 cars: 1 White, 1 Silver, 1 Grey, 1 Other, 1 not sure"), "summary counts Other: " + s.summary());
        SurveyStore again = new SurveyStore(d[0], d[1]);
        again.load("x");
        check(again.tally()[0] == 2 && again.tally()[1] == 1, "tally survives a relaunch");
    }

    /** How long saves take as a session grows (CP17 note). Reported, not checked: it depends on the machine. */
    static void bigSession() throws Exception {
        File[] d = fresh("big");
        SurveyStore s = new SurveyStore(d[0], d[1]);
        s.load("x");
        long worst = 0, last = 0;
        int n = 600;
        for (int i = 0; i < n; i++) {
            long t = System.nanoTime();
            SurveyRecord r = car("f" + i, 0, i % 3 == 0 ? SurveyLabel.GREY : SurveyLabel.WHITE);
            // A full-size colour table: sampleBox takes at most about 25 x 17 pixels, here all distinct (worst case).
            int[] body = new int[425];
            java.util.Random rnd = new java.util.Random(i);
            for (int k = 0; k < body.length; k++) body[k] = 0xFF000000 | (rnd.nextInt(256) << 16) | (rnd.nextInt(256) << 8) | rnd.nextInt(256);
            r.colours = SurveyRecord.histogram(body, body.length);
            r.samples = body.length;
            s.save(r);
            s.tally();
            long ms = (System.nanoTime() - t) / 1000000;
            worst = Math.max(worst, ms);
            if (i == n - 1) last = ms;
        }
        check(s.count() == n && lines(new File(d[0], "survey/records.jsonl")).size() == n, "a long session keeps every car");
        System.out.println("big session: " + n + " cars, last save " + last + " ms, worst " + worst + " ms, file "
                + new File(d[0], "survey/records.jsonl").length() / 1024 + " KB");
    }
}
