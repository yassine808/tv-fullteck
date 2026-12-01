package com.tvhome.modern;

import android.media.audiofx.Visualizer;

/**
 * The beat of whatever the TV plays, for the home's motes: the output mix (audio session 0) through
 * {@link Visualizer}, FFT at the highest rate the device allows. The level is the bass energy
 * (about 40-260 Hz) against its own slow average, so it rises on kicks and onsets, not on loudness.
 *
 * Needs RECORD_AUDIO and MODIFY_AUDIO_SETTINGS (granted once by apply-tv.ps1); without them, or if
 * the device refuses session 0, {@link #start} returns false and the home simply does not pulse.
 */
final class Beat {

    interface Sink {
        void level(float l);
    }

    private Visualizer vis;
    private float avg = 1f, prev;

    boolean running() {
        return vis != null;
    }

    boolean start(final Sink sink) {
        if (vis != null) {
            return true;
        }
        try {
            Visualizer v = new Visualizer(0);
            v.setEnabled(false);
            int[] range = Visualizer.getCaptureSizeRange();
            v.setCaptureSize(Math.max(range[0], Math.min(1024, range[1])));
            final int rate = v.getSamplingRate();   // mHz
            v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer x, byte[] w, int r) {
                }

                @Override
                public void onFftDataCapture(Visualizer x, byte[] fft, int r) {
                    sink.level(level(fft, rate));
                }
            }, Visualizer.getMaxCaptureRate(), false, true);
            v.setEnabled(true);
            vis = v;
            return true;
        } catch (Throwable t) {
            stop();
            return false;
        }
    }

    private float level(byte[] fft, int rateMilliHz) {
        int n = fft.length;              // n bytes = n/2 complex bins over 0 .. rate/2
        float hzPerBin = (rateMilliHz / 1000f) / n;
        int lo = Math.max(1, (int) (40 / hzPerBin)), hi = Math.max(lo + 1, Math.min(n / 2 - 1, (int) (260 / hzPerBin)));
        float e = 0;
        for (int k = lo; k <= hi; k++) {
            float re = fft[2 * k], im = fft[2 * k + 1];
            e += (float) Math.sqrt(re * re + im * im);
        }
        e /= (hi - lo + 1);
        avg += (e - avg) * .06f;                       // ~1 s at ~20 captures a second
        float onset = Math.max(0f, e - prev);
        prev = e;
        float l = Math.max(0f, (e / Math.max(1f, avg) - 1.05f) / 1.1f) + onset / Math.max(4f, avg) * .6f;
        return Math.min(1f, l);
    }

    void stop() {
        if (vis != null) {
            try {
                vis.setEnabled(false);
                vis.release();
            } catch (Throwable ignored) {
            }
            vis = null;
        }
    }
}
