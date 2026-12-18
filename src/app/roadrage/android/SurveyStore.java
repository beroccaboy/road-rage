package app.roadrage.android;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import app.roadrage.core.Box;
import app.roadrage.core.SurveyRecord;

/**
 * Keeps survey results in the app's own storage: one line of numbers per labelled car in
 * records.jsonl, a small picture of each frozen frame and of each car. Pictures are shrunk
 * by averaging (frames 160 px wide, cars 64 px) so number plates can't be read.
 */
final class SurveyStore {
    private final File dir;
    private final File records;
    private final File cache;

    SurveyStore(Context context) {
        dir = new File(context.getFilesDir(), "survey");
        dir.mkdirs();
        records = new File(dir, "records.jsonl");
        cache = new File(context.getCacheDir(), "survey-out");
    }

    int count() {
        String[] cars = dir.list();
        int n = 0;
        if (cars != null) for (String s : cars) if (s.startsWith("c") && s.endsWith(".png")) n++;
        return n;
    }

    String nextFrameId() {
        return "f" + new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date());
    }

    void save(SurveyRecord r, SurveyActivity.Frame f) throws IOException {
        r.id = nextCarNumber();
        r.time = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.ROOT).format(new Date());
        File frameFile = new File(dir, f.id + ".png");
        if (!frameFile.exists()) {
            writePng(SurveyRecord.shrink(f.argb, f.width, f.height, 0, 0, f.width, f.height, SurveyRecord.FRAME_THUMB_WIDTH), frameFile);
        }
        Box b = r.box;
        int[] car = SurveyRecord.shrink(f.argb, f.width, f.height,
                (int) (b.left * f.width), (int) (b.top * f.height), (int) Math.ceil(b.right * f.width), (int) Math.ceil(b.bottom * f.height),
                SurveyRecord.CAR_THUMB_WIDTH);
        writePng(car, new File(dir, String.format(Locale.ROOT, "c%05d.png", r.id)));
        Writer w = new OutputStreamWriter(new FileOutputStream(records, true), "UTF-8");
        try { w.write(r.toJson()); w.write('\n'); } finally { w.close(); }
    }

    private int nextCarNumber() {
        int max = 0;
        String[] names = dir.list();
        if (names != null) for (String s : names) {
            if (s.startsWith("c") && s.endsWith(".png")) {
                try { max = Math.max(max, Integer.parseInt(s.substring(1, s.length() - 4))); } catch (NumberFormatException ignored) { }
            }
        }
        return max + 1;
    }

    private static void writePng(int[] shrunk, File out) throws IOException {
        int w = shrunk[0], h = shrunk[1];
        if (w <= 0 || h <= 0) return;
        Bitmap bmp = Bitmap.createBitmap(shrunk, 2, w, w, h, Bitmap.Config.ARGB_8888);
        FileOutputStream os = new FileOutputStream(out);
        try { bmp.compress(Bitmap.CompressFormat.PNG, 100, os); } finally { os.close(); bmp.recycle(); }
    }

    /** Packs everything into one zip in the cache, ready to share. */
    File zip() throws IOException {
        cache.mkdirs();
        File[] old = cache.listFiles();
        if (old != null) for (File o : old) o.delete();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date());
        File out = new File(cache, "RoadRage-survey-" + stamp + "-" + count() + "cars.zip");
        ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out));
        try {
            File[] files = dir.listFiles();
            byte[] buf = new byte[16 << 10];
            if (files != null) for (File f : files) {
                zip.putNextEntry(new ZipEntry("survey/" + f.getName()));
                FileInputStream in = new FileInputStream(f);
                try { int n; while ((n = in.read(buf)) > 0) zip.write(buf, 0, n); } finally { in.close(); }
                zip.closeEntry();
            }
        } finally {
            zip.close();
        }
        return out;
    }

    void clear() {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
        File[] out = cache.listFiles();
        if (out != null) for (File f : out) f.delete();
    }
}
