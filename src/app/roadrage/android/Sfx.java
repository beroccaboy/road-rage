package app.roadrage.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.SoundPool;

import app.roadrage.R;

/** The game's little sound effects, made in tools/sounds, with an on/off switch kept on the phone. */
final class Sfx {
    static final int CATCH = 0, GOLDEN = 1, BADGE = 2, MISS = 3, WRONG = 4, TICK = 5, TIME_UP = 6, TAP = 7, NEW_TARGET = 8;
    private static final int[] RAW = {R.raw.sfx_catch, R.raw.sfx_golden, R.raw.sfx_badge, R.raw.sfx_miss,
            R.raw.sfx_wrong, R.raw.sfx_tick, R.raw.sfx_timeup, R.raw.sfx_tap, R.raw.sfx_newtarget};
    private static final float[] VOLUME = {1f, 1f, 0.9f, 0.6f, 0.6f, 0.55f, 0.7f, 0.5f, 0.45f};

    private final SoundPool pool;
    private final int[] ids = new int[RAW.length];
    private final boolean[] ready = new boolean[RAW.length]; // RR-014: a sound plays only once it has loaded
    private final SharedPreferences prefs;

    Sfx(Context context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
        pool = new SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override public void onLoadComplete(SoundPool p, int sampleId, int status) {
                if (status != 0) return;
                synchronized (ready) {
                    for (int i = 0; i < ids.length; i++) if (ids[i] == sampleId) ready[i] = true;
                }
            }
        });
        synchronized (ready) {
            for (int i = 0; i < RAW.length; i++) ids[i] = pool.load(context, RAW[i], 1);
        }
    }

    static boolean isOn(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("sound", true);
    }

    static void setOn(Context context, boolean on) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("sound", on).apply();
    }

    /**
     * Plays a sound if sound is on and it has finished loading. A sound asked for before then is
     * dropped rather than played late; what's on screen already shows what happened.
     */
    void play(int sound) {
        if (!prefs.getBoolean("sound", true)) return;
        synchronized (ready) { if (!ready[sound]) return; }
        float v = VOLUME[sound];
        pool.play(ids[sound], v, v, 1, 0, 1f);
    }

    void release() { pool.release(); }
}
