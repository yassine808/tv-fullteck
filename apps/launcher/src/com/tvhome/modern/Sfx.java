package com.tvhome.modern;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Random;

/**
 * Calm UI sounds: the recorded set in assets/sfx (Kenney "Interface Sounds", CC0: glass tick, soft
 * switch, select, back, muted drop, rising chord), or, if missing, tones synthesised at start-up.
 *
 * Every sound is a few sine partials with a 3-6 ms attack and an exponential decay, run
 * through a gentle one-pole low-pass so nothing is bright or clicky. They are rendered to
 * 16-bit WAV in the cache dir and played through SoundPool, which keeps latency low.
 * Repeated moves get a tiny pitch jitter so holding a key never sounds like a machine gun.
 */
public final class Sfx {

    public static final int MOVE = 0, ROW = 1, SELECT = 2, BACK = 3, BUMP = 4, INTRO = 5;
    private static final int RATE = 44100;
    private static final float MASTER = 0.55f;

    private final int[] ids = new int[6];
    private final boolean[] loaded = new boolean[6];
    private final Random random = new Random();
    private SoundPool pool;
    private long lastMove;
    private int pendingIntro = -1;

    public void init(final Context ctx) {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attrs).build();
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override
            public void onLoadComplete(SoundPool p, int sampleId, int status) {
                for (int i = 0; i < ids.length; i++) {
                    if (ids[i] == sampleId && status == 0) {
                        loaded[i] = true;
                        if (pendingIntro == i) {
                            pendingIntro = -1;
                            play(i);
                        }
                    }
                }
            }
        });
        new Thread(new Runnable() {
            @Override
            public void run() {
                File dir = new File(ctx.getCacheDir(), "sfx-v1");
                dir.mkdirs();
                float[][] all = {move(), row(), select(), back(), bump(), intro()};
                for (int i = 0; i < all.length; i++) {
                    File f = new File(dir, i + ".wav");
                    try {
                        // the recorded set first (assets/sfx, Kenney "Interface Sounds", CC0); the synth as fallback
                        try {
                            ids[i] = pool.load(ctx.getAssets().openFd("sfx/" + i + ".wav"), 1);
                            continue;
                        } catch (Exception noAsset) {
                            // fall through
                        }
                        if (!f.exists()) {
                            writeWav(f, all[i]);
                        }
                        ids[i] = pool.load(f.getAbsolutePath(), 1);
                    } catch (Exception ignored) {
                    }
                }
            }
        }, "sfx-synth").start();
    }

    /** From Settings: sounds on/off, level 1 (soft) .. 3 (loud), and the start-up chord. */
    public boolean enabled = true, introEnabled = true;
    public float level = 1f;

    public void configure(boolean on, int lvl, boolean intro) {
        enabled = on;
        introEnabled = intro;
        level = lvl <= 1 ? .55f : lvl >= 3 ? 1.45f : 1f;
    }

    public void play(int which) {
        if (pool == null || !enabled || (which == INTRO && !introEnabled)) {
            return;
        }
        if (which == MOVE) {
            long now = SystemClock.uptimeMillis();
            if (now - lastMove < 55) {
                return;   // key repeat: keep it a soft patter, not a buzz
            }
            lastMove = now;
        }
        if (!loaded[which]) {
            if (which == INTRO) {
                pendingIntro = which;
            }
            return;
        }
        float vol = Math.min(1f, MASTER * level) * (which == INTRO ? 0.8f : which == MOVE ? 0.7f : 1f);
        float rate = (which == MOVE || which == ROW) ? 0.985f + random.nextFloat() * 0.03f : 1f;
        pool.play(ids[which], vol, vol, 1, 0, rate);
    }

    public void release() {
        if (pool != null) {
            pool.release();
            pool = null;
        }
    }

    // ---------------------------------------------------------------- synthesis

    private static float[] buf(double seconds) {
        return new float[(int) (seconds * RATE)];
    }

    /** Adds one note: partials {ratio, gain}, attack (s), decay time constant (s). */
    private static void note(float[] out, double start, double freq, double[][] partials,
                             double attack, double tau, double gain) {
        int s0 = (int) (start * RATE);
        for (int i = s0; i < out.length; i++) {
            double t = (i - s0) / (double) RATE;
            double env = (t < attack ? t / attack : 1.0) * Math.exp(-t / tau);
            if (env < 1e-4 && t > attack) {
                break;
            }
            double v = 0;
            for (double[] p : partials) {
                // higher partials die faster, like a struck glass / soft mallet
                v += p[1] * Math.sin(2 * Math.PI * freq * p[0] * t) * Math.exp(-t * (p[0] - 1) * 6);
            }
            out[i] += (float) (v * env * gain);
        }
    }

    private static final double[][] SOFT = {{1, 1}, {2, .16}, {3, .04}};
    private static final double[][] BELL = {{1, 1}, {2.0, .22}, {2.76, .12}, {5.4, .04}};
    private static final double[][] PAD = {{1, 1}, {2, .08}};

    private static float[] move() {
        float[] b = buf(.20);
        note(b, 0, 783.99, SOFT, .004, .045, .5);          // G5, very short
        return finish(b, .45);
    }

    private static float[] row() {
        float[] b = buf(.26);
        note(b, 0, 587.33, SOFT, .005, .06, .5);           // D5
        note(b, .035, 880.0, SOFT, .005, .05, .25);        // A5 grace note
        return finish(b, .45);
    }

    private static float[] select() {
        float[] b = buf(.9);
        note(b, 0, 659.25, BELL, .004, .22, .5);           // E5
        note(b, .075, 987.77, BELL, .004, .30, .42);       // B5 — a calm fifth
        return finish(b, .55);
    }

    private static float[] back() {
        float[] b = buf(.7);
        note(b, 0, 880.0, BELL, .004, .16, .4);            // A5
        note(b, .07, 587.33, BELL, .004, .24, .45);        // D5
        return finish(b, .5);
    }

    private static float[] bump() {
        float[] b = buf(.16);
        note(b, 0, 220.0, SOFT, .006, .04, .6);            // soft low knock at a row end
        return finish(b, .4);
    }

    private static float[] intro() {
        float[] b = buf(2.6);
        double[] chord = {261.63, 329.63, 392.0, 493.88, 587.33};   // Cmaj9, slowly bloomed
        for (int i = 0; i < chord.length; i++) {
            note(b, i * .09, chord[i], PAD, .35, .85, .22);
            note(b, i * .09, chord[i] * 1.003, PAD, .35, .85, .12);  // slight detune = warmth
        }
        note(b, .55, 1318.5, BELL, .01, .5, .08);                      // a single shimmer on top
        return finish(b, .5);
    }

    /** Low-pass, short fade-out, normalise to the given peak. */
    private static float[] finish(float[] b, double peak) {
        float y = 0;
        float a = 0.35f;
        float max = 1e-6f;
        for (int i = 0; i < b.length; i++) {
            y += a * (b[i] - y);
            b[i] = y;
            max = Math.max(max, Math.abs(y));
        }
        int fade = Math.min(b.length, RATE / 50);
        for (int i = 0; i < fade; i++) {
            b[b.length - 1 - i] *= i / (float) fade;
        }
        float k = (float) (peak / max);
        for (int i = 0; i < b.length; i++) {
            b[i] *= k;
        }
        return b;
    }

    private static void writeWav(File f, float[] s) throws Exception {
        int dataLen = s.length * 2;
        byte[] out = new byte[44 + dataLen];
        put(out, 0, "RIFF");
        le32(out, 4, 36 + dataLen);
        put(out, 8, "WAVEfmt ");
        le32(out, 16, 16);
        le16(out, 20, 1);
        le16(out, 22, 1);
        le32(out, 24, RATE);
        le32(out, 28, RATE * 2);
        le16(out, 32, 2);
        le16(out, 34, 16);
        put(out, 36, "data");
        le32(out, 40, dataLen);
        for (int i = 0; i < s.length; i++) {
            int v = Math.round(Math.max(-1f, Math.min(1f, s[i])) * 32767f);
            le16(out, 44 + i * 2, v);
        }
        File tmp = new File(f.getPath() + ".tmp");
        FileOutputStream fo = new FileOutputStream(tmp);
        try {
            fo.write(out);
        } finally {
            fo.close();
        }
        tmp.renameTo(f);
    }

    private static void put(byte[] b, int o, String s) {
        for (int i = 0; i < s.length(); i++) {
            b[o + i] = (byte) s.charAt(i);
        }
    }

    private static void le16(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
    }

    private static void le32(byte[] b, int o, int v) {
        le16(b, o, v);
        le16(b, o + 2, v >> 16);
    }
}
