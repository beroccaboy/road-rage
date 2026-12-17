package app.roadrage.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Matches each frame's detections to the vehicles already being followed, by how much
 * their boxes overlap. This is how a caught car stays caught: its track keeps its
 * caught flag while it stays on screen. Once a car leaves the screen it is forgotten.
 */
public final class Tracker {
    public static final float MATCH_IOU = 0.25f;
    public static final int MAX_MISSED_FRAMES = 8;
    public static final int FRAMES_TO_CONFIRM = 3;
    private static final float SMOOTHING = 0.6f;

    private final List<Track> tracks = new ArrayList<>();
    private int nextId = 1;

    /** Updates the tracks and returns those that were confirmed in this frame. */
    public List<Track> update(List<Detection> detections, long now) {
        List<Track> newlyConfirmed = new ArrayList<>();
        int nt = tracks.size(), nd = detections.size();
        boolean[] trackUsed = new boolean[nt];
        boolean[] detUsed = new boolean[nd];

        List<float[]> pairs = new ArrayList<>();
        for (int t = 0; t < nt; t++) {
            for (int d = 0; d < nd; d++) {
                float iou = Box.iou(tracks.get(t).box, detections.get(d).box);
                if (iou >= MATCH_IOU) pairs.add(new float[]{iou, t, d});
            }
        }
        Collections.sort(pairs, new Comparator<float[]>() {
            @Override public int compare(float[] a, float[] b) { return Float.compare(b[0], a[0]); }
        });
        for (float[] p : pairs) {
            int t = (int) p[1], d = (int) p[2];
            if (trackUsed[t] || detUsed[d]) continue;
            trackUsed[t] = true;
            detUsed[d] = true;
            Track track = tracks.get(t);
            Detection det = detections.get(d);
            Box b = track.box;
            b.left += (det.box.left - b.left) * SMOOTHING;
            b.top += (det.box.top - b.top) * SMOOTHING;
            b.right += (det.box.right - b.right) * SMOOTHING;
            b.bottom += (det.box.bottom - b.bottom) * SMOOTHING;
            track.vote(det.colour, det.score);
            track.missedFrames = 0;
            track.framesSeen++;
            if (!track.confirmed && track.framesSeen >= FRAMES_TO_CONFIRM) {
                track.confirmed = true;
                newlyConfirmed.add(track);
            }
        }
        for (int t = nt - 1; t >= 0; t--) {
            if (trackUsed[t]) continue;
            Track track = tracks.get(t);
            track.missedFrames++;
            if (track.missedFrames > MAX_MISSED_FRAMES) tracks.remove(t);
        }
        for (int d = 0; d < nd; d++) {
            if (detUsed[d]) continue;
            Detection det = detections.get(d);
            Track track = new Track(nextId++, det.box, now);
            track.vote(det.colour, det.score);
            track.framesSeen = 1;
            tracks.add(track);
        }
        return newlyConfirmed;
    }

    /** A copy of the current tracks, safe to hand to the drawing thread. */
    public List<Track> snapshot() { return new ArrayList<>(tracks); }

    public void clear() { tracks.clear(); }
}
