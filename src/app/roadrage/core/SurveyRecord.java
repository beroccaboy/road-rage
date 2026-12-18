package app.roadrage.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One car labelled in the colour survey: what the app read, what the tester says it really is,
 * the frame's light and how many of each colour the classifier sampled on the car's body.
 * Numbers only. No pictures, no pixel positions, no clock time and no device details (RR-023):
 * the body colours are a table of colour and count, which is all the classifier uses.
 */
public final class SurveyRecord {
    public static final int FORMAT = 2;
    /** Earlier frames followed back for the trail (RR-016): enough to see a read settle or flicker. */
    public static final int TRAIL_FRAMES = 8;
    static final float TRAIL_MATCH = 0.30f;

    public String session = "", frame = "";
    /** Which car in the frame, and the frame's number since the survey was opened (-1 unknown). */
    public int det, seq = -1;
    public int frameWidth, frameHeight;
    public SurveyLabel label;          // null means "not sure"
    /** The tester's short name for an Other colour (SurveyLabel.cleanName), else empty. */
    public String otherName = "";
    /** The weather the tester set for the session: sunny, cloudy, rain, dusk, night, carpark, or empty if not set. */
    public String weather = "";
    /** How the label was given: "right" (the tester confirmed the app's read) or "pick" (chose a colour). */
    public String via = "pick";
    public CarColour app;
    public CarColour[] also = ColourClassifier.NONE;
    /** Colour share of the winner; score as the game ranks it; the detector's own confidence (-1 unknown). */
    public float share, score, detScore = -1f;
    public ColourClassifier.Light light;
    public Box box;
    /** Body colours as pairs: rgb, count, sorted by rgb. Every sampled pixel is counted. */
    public int[] colours = new int[0];
    public int samples;
    /** Camera settings when known: exposure compensation step and white-balance mode. Settings, not measurements. */
    public String exposure = "", whiteBalance = "";
    public Step[] trail = new Step[0];
    public String classifier = ColourClassifier.VERSION, version = "";
    /** Where the record came from when it wasn't written by this format: "0.5.4" for an upgraded one. */
    public String from = "";

    /** What the app read for the same car a few frames earlier. colour null means the car wasn't found then. */
    public static final class Step {
        public final int df;
        public final CarColour colour;
        public final CarColour[] also;
        public final float score;

        public Step(int df, CarColour colour, CarColour[] also, float score) {
            this.df = df; this.colour = colour; this.also = also == null ? ColourClassifier.NONE : also; this.score = score;
        }
    }

    /** One record per car per frame: labelling the same car again replaces the first label. */
    public String key() { return session + "/" + frame + "/" + det; }

    /** Counts each colour in the sample. Order and position are dropped; how many of each is kept. */
    public static int[] histogram(int[] pixels, int count) {
        int[] rgb = new int[count];
        for (int i = 0; i < count; i++) rgb[i] = pixels[i] & 0xFFFFFF;
        Arrays.sort(rgb);
        int[] out = new int[count * 2];
        int n = 0;
        for (int i = 0; i < count; ) {
            int j = i;
            while (j < count && rgb[j] == rgb[i]) j++;
            out[n++] = rgb[i];
            out[n++] = j - i;
            i = j;
        }
        return Arrays.copyOf(out, n);
    }

    /** The sampled pixels back from a histogram, for replaying the classifier on a record. */
    public static int[] expand(int[] histogram) {
        int total = 0;
        for (int i = 1; i < histogram.length; i += 2) total += histogram[i];
        int[] out = new int[total];
        int n = 0;
        for (int i = 0; i + 1 < histogram.length; i += 2)
            for (int k = 0; k < histogram[i + 1]; k++) out[n++] = 0xFF000000 | histogram[i];
        return out;
    }

    /** A plain word for the light, for grouping: dark, dull, bright or sun. */
    public static String lightKind(ColourClassifier.Light light) {
        if (light == null) return "";
        if (light.sunny) return "sun";
        if (light.level < 0.25f) return "dark";
        if (light.level < 0.50f) return "dull";
        return "bright";
    }

    /**
     * Follows a car back through earlier frames by overlap. seqs[i] and found.get(i) are one earlier
     * frame each, oldest first; the frozen frame is frameSeq. Newest earlier frames come first in the result.
     */
    public static Step[] trail(int[] seqs, List<List<Detection>> found, int frameSeq, Box box) {
        List<Step> out = new ArrayList<>();
        Box cur = box;
        for (int i = found.size() - 1; i >= 0 && out.size() < TRAIL_FRAMES; i--) {
            Detection best = null;
            float bestIou = TRAIL_MATCH;
            for (Detection d : found.get(i)) {
                float iou = Box.iou(cur, d.box);
                if (iou >= bestIou) { best = d; bestIou = iou; }
            }
            int df = seqs[i] - frameSeq;
            if (best == null) out.add(new Step(df, null, null, 0f));
            else { out.add(new Step(df, best.colour, best.also, best.score)); cur = best.box; }
        }
        return out.toArray(new Step[0]);
    }

    public String toJson() {
        StringBuilder b = new StringBuilder(512 + colours.length * 6);
        b.append("{\"key\":\"").append(esc(key())).append('"')
                .append(",\"format\":").append(FORMAT)
                .append(",\"session\":\"").append(esc(session)).append('"')
                .append(",\"frame\":\"").append(esc(frame)).append('"')
                .append(",\"det\":").append(det).append(",\"seq\":").append(seq)
                .append(",\"frameW\":").append(frameWidth).append(",\"frameH\":").append(frameHeight)
                .append(",\"label\":").append(label == null ? "null" : "\"" + label.name() + "\"")
                .append(",\"labelGame\":").append(label == null || label.game == null ? "null" : "\"" + label.game.name() + "\"");
        if (label == SurveyLabel.OTHER) b.append(",\"other\":\"").append(esc(SurveyLabel.cleanName(otherName))).append('"');
        b.append(",\"via\":\"").append(esc(via)).append('"')
                .append(",\"weather\":\"").append(esc(weather)).append('"')
                .append(",\"app\":\"").append(app == null ? "" : app.name()).append('"');
        names(b.append(",\"also\":"), also);
        b.append(",\"share\":").append(f(share)).append(",\"score\":").append(f(score))
                .append(",\"detScore\":").append(f(detScore));
        if (light != null) {
            b.append(",\"level\":").append(f(light.level)).append(",\"contrast\":").append(f(light.contrast))
                    .append(",\"whiteCut\":").append(f(light.whiteCut)).append(",\"sunny\":").append(light.sunny)
                    .append(",\"lightKind\":\"").append(lightKind(light)).append('"');
        }
        if (box != null) {
            b.append(",\"box\":[").append(f(box.left)).append(',').append(f(box.top)).append(',')
                    .append(f(box.right)).append(',').append(f(box.bottom)).append(']');
        }
        b.append(",\"exposure\":\"").append(esc(exposure)).append("\",\"whiteBalance\":\"").append(esc(whiteBalance)).append('"');
        b.append(",\"trail\":[");
        for (int i = 0; i < trail.length; i++) {
            Step s = trail[i];
            b.append(i == 0 ? "" : ",").append("{\"df\":").append(s.df)
                    .append(",\"c\":").append(s.colour == null ? "null" : "\"" + s.colour.name() + "\"");
            names(b.append(",\"also\":"), s.also);
            b.append(",\"score\":").append(f(s.score)).append('}');
        }
        b.append(']');
        b.append(",\"classifier\":\"").append(esc(classifier)).append("\",\"version\":\"").append(esc(version)).append('"');
        if (!from.isEmpty()) b.append(",\"from\":\"").append(esc(from)).append('"');
        b.append(",\"samples\":").append(samples).append(",\"colours\":\"");
        for (int i = 0; i + 1 < colours.length; i += 2) {
            if (i > 0) b.append(',');
            b.append(String.format(Locale.ROOT, "%06x:%d", colours[i] & 0xFFFFFF, colours[i + 1]));
        }
        return b.append("\"}").toString();
    }

    private static final Pattern KEY = Pattern.compile("^\\{\"key\":\"([^\"\\\\]+)\",\"format\":" + FORMAT + ",.*\"colours\":\"[0-9a-f:,]*\"\\}$");

    /** The key of a well-formed record line, or null if the line is cut short or not one of ours. */
    public static String keyOf(String line) {
        if (line == null) return null;
        Matcher m = KEY.matcher(line);
        return m.matches() ? m.group(1) : null;
    }

    /** The label of a record line ("WHITE", "SILVER"...), or null for not sure or a bad line. */
    public static String labelOf(String line) {
        Matcher m = Pattern.compile("\"label\":\"([A-Z]+)\"").matcher(line);
        return m.find() ? m.group(1) : null;
    }

    /** True if the tester said the app was right, false if wrong, null for not sure, Other or a bad line. */
    public static Boolean verdictOf(String line) {
        if (line == null) return null;
        Matcher g = Pattern.compile("\"labelGame\":\"([A-Z]+)\"").matcher(line);
        Matcher a = Pattern.compile("\"app\":\"([A-Z]+)\"").matcher(line);
        if (!g.find() || !a.find()) return null;
        return g.group(1).equals(a.group(1));
    }

    /**
     * Upgrades a line written by 0.5.4 to this format: drops clock time, device and the ordered
     * pixel band (kept as counts), and gives the frame a fresh id from frameIds. Null if it can't be read.
     */
    public static SurveyRecord fromLegacy(String line, String session, Map<String, String> frameIds, Map<String, Integer> carsInFrame) {
        try {
            String oldFrame = str(line, "frame");
            if (oldFrame == null || !line.trim().endsWith("}")) return null;
            SurveyRecord r = new SurveyRecord();
            r.session = session;
            String id = frameIds.get(oldFrame);
            if (id == null) { id = "u" + (frameIds.size() + 1); frameIds.put(oldFrame, id); }
            r.frame = id;
            Integer n = carsInFrame.get(id);
            r.det = n == null ? 0 : n;
            carsInFrame.put(id, r.det + 1);
            r.frameWidth = (int) num(line, "frameW");
            r.frameHeight = (int) num(line, "frameH");
            r.label = line.contains("\"label\":null") ? null : SurveyLabel.fromName(str(line, "label"));
            if (r.label == null && !line.contains("\"label\":null")) return null;
            r.app = CarColour.valueOf(str(line, "app"));
            Matcher a = Pattern.compile("\"also\":\\[([^\\]]*)\\]").matcher(line);
            if (a.find() && !a.group(1).isEmpty()) {
                String[] parts = a.group(1).replace("\"", "").split(",");
                r.also = new CarColour[parts.length];
                for (int i = 0; i < parts.length; i++) r.also[i] = CarColour.valueOf(parts[i]);
            }
            r.share = (float) num(line, "share");
            r.score = (float) num(line, "score");
            r.light = new ColourClassifier.Light((float) num(line, "level"), (float) num(line, "contrast"));
            Matcher bx = Pattern.compile("\"box\":\\[([^\\]]*)\\]").matcher(line);
            if (bx.find()) {
                String[] v = bx.group(1).split(",");
                r.box = new Box(Float.parseFloat(v[0]), Float.parseFloat(v[1]), Float.parseFloat(v[2]), Float.parseFloat(v[3]));
            }
            String band = str(line, "band");
            int[] px = new int[0];
            if (band != null && !band.isEmpty()) {
                String[] hex = band.split(",");
                px = new int[hex.length];
                for (int i = 0; i < hex.length; i++) px[i] = Integer.parseInt(hex[i], 16);
            }
            r.colours = histogram(px, px.length);
            r.samples = px.length;
            r.classifier = "";
            r.version = "0.5.4";
            r.from = "0.5.4";
            return r;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String str(String line, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":\"([^\"]*)\"").matcher(line);
        return m.find() ? m.group(1) : null;
    }

    private static double num(String line, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":(-?[0-9.]+)").matcher(line);
        if (!m.find()) throw new IllegalArgumentException(key);
        return Double.parseDouble(m.group(1));
    }

    private static void names(StringBuilder b, CarColour[] cs) {
        b.append('[');
        for (int i = 0; i < cs.length; i++) b.append(i == 0 ? "" : ",").append('"').append(cs[i].name()).append('"');
        b.append(']');
    }

    private static String f(float v) { return String.format(Locale.ROOT, "%.4f", v); }

    private static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }
}
