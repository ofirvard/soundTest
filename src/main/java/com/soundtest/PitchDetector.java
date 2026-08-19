package com.soundtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Detects one or more simultaneously sounding musical notes in a block of audio.
 *
 * <p>Approach: FFT the (windowed) signal, pick spectral peaks above a noise floor, then
 * walk peaks from loudest to quietest, accepting a peak as a new fundamental only if it
 * is not explained as a harmonic (integer multiple) of an already-accepted fundamental.
 * This is a simple heuristic, not a full polyphonic transcription model, but works
 * reasonably well for clean chords (piano, guitar, voice) with a handful of notes.
 */
final class PitchDetector {

    private static final double MIN_FREQ = 27.5;   // A0
    private static final double MAX_FREQ = 4200.0; // just above C8
    private static final double SILENCE_RMS_THRESHOLD = 0.015;
    private static final double PEAK_RELATIVE_THRESHOLD = 0.32; // fraction of the loudest bin
    private static final int MAX_NOTES = 6;
    private static final int MAX_HARMONIC = 8;
    private static final double HARMONIC_TOLERANCE_CENTS = 45.0;
    // A quieter peak is only trusted to demote an already-accepted fundamental down to a
    // subharmonic of it (see indexOfHarmonicOf) if it's at least this loud relative to that
    // fundamental — otherwise incidental low-level noise near an exact octave/fifth/etc.
    // below a correctly-detected note keeps flipping it down an octave.
    private static final double SUBHARMONIC_REPLACE_MIN_RATIO = 0.5;

    private final int fftSize;
    private final double sampleRate;
    private final double[] hannWindow;
    private double lastRms;

    PitchDetector(int fftSize, double sampleRate) {
        this.fftSize = fftSize;
        this.sampleRate = sampleRate;
        this.hannWindow = new double[fftSize];
        for (int i = 0; i < fftSize; i++) {
            hannWindow[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (fftSize - 1));
        }
    }

    /** samples must contain exactly fftSize values, normalized to roughly [-1, 1]. */
    List<DetectedNote> detect(double[] samples) {
        double sumSq = 0;
        double[] re = new double[fftSize];
        double[] im = new double[fftSize];
        for (int i = 0; i < fftSize; i++) {
            double s = samples[i];
            sumSq += s * s;
            re[i] = s * hannWindow[i];
        }

        double rms = Math.sqrt(sumSq / fftSize);
        lastRms = rms;
        if (rms < SILENCE_RMS_THRESHOLD) {
            return Collections.emptyList();
        }

        FFT.transform(re, im);

        int half = fftSize / 2;
        double[] mag = new double[half];
        double maxMag = 0;
        for (int i = 0; i < half; i++) {
            mag[i] = Math.hypot(re[i], im[i]);
            maxMag = Math.max(maxMag, mag[i]);
        }
        if (maxMag <= 0) {
            return Collections.emptyList();
        }

        int minBin = Math.max(1, (int) Math.floor(MIN_FREQ * fftSize / sampleRate));
        int maxBin = Math.min(half - 2, (int) Math.ceil(MAX_FREQ * fftSize / sampleRate));
        double threshold = maxMag * PEAK_RELATIVE_THRESHOLD;

        List<double[]> peaks = new ArrayList<>(); // {frequencyHz, magnitude}
        for (int i = minBin; i <= maxBin; i++) {
            if (mag[i] > threshold && mag[i] > mag[i - 1] && mag[i] > mag[i + 1]) {
                double alpha = mag[i - 1];
                double beta = mag[i];
                double gamma = mag[i + 1];
                double denom = alpha - 2 * beta + gamma;
                double p = denom != 0 ? 0.5 * (alpha - gamma) / denom : 0;
                double freq = (i + p) * sampleRate / fftSize;
                peaks.add(new double[]{freq, beta});
            }
        }
        peaks.sort((a, b) -> Double.compare(b[1], a[1]));

        List<double[]> fundamentals = new ArrayList<>(); // {frequencyHz, magnitude}
        for (double[] peak : peaks) {
            double freq = peak[0];
            double magnitude = peak[1];
            if (isHarmonicOfKnown(freq, fundamentals)) {
                continue;
            }
            int subharmonicOf = indexOfHarmonicOf(freq, fundamentals);
            if (subharmonicOf >= 0) {
                // freq is lower than an already-accepted "fundamental" but that fundamental is
                // actually one of freq's harmonics (e.g. the true fundamental was quieter than
                // its 2nd/3rd partial). freq is the truer fundamental, so replace it — but only
                // if freq is itself loud enough to trust; otherwise it's more likely incidental
                // low-level noise than a real subharmonic correction.
                double existingMagnitude = fundamentals.get(subharmonicOf)[1];
                if (magnitude >= SUBHARMONIC_REPLACE_MIN_RATIO * existingMagnitude) {
                    fundamentals.set(subharmonicOf, new double[]{freq, magnitude});
                }
            } else if (fundamentals.size() < MAX_NOTES) {
                fundamentals.add(new double[]{freq, magnitude});
            }
        }

        fundamentals.sort(Comparator.comparingDouble(f -> f[0]));
        List<DetectedNote> result = new ArrayList<>();
        for (double[] f : fundamentals) {
            result.add(new DetectedNote(NoteUtils.frequencyToNote(f[0]), f[0]));
        }
        return result;
    }

    /** RMS level (roughly [0, 1]) measured by the most recent call to {@link #detect}. */
    double lastRms() {
        return lastRms;
    }

    private static boolean isHarmonicOfKnown(double freq, List<double[]> fundamentals) {
        for (double[] fundamental : fundamentals) {
            double f0 = fundamental[0];
            for (int h = 1; h <= MAX_HARMONIC; h++) {
                double expected = f0 * h;
                double centsDiff = 1200 * Math.log(freq / expected) / Math.log(2);
                if (Math.abs(centsDiff) < HARMONIC_TOLERANCE_CENTS) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Returns the index of a fundamental that is itself an upper harmonic of freq, or -1. */
    private static int indexOfHarmonicOf(double freq, List<double[]> fundamentals) {
        for (int i = 0; i < fundamentals.size(); i++) {
            double f0 = fundamentals.get(i)[0];
            for (int h = 2; h <= MAX_HARMONIC; h++) {
                double expected = freq * h;
                double centsDiff = 1200 * Math.log(f0 / expected) / Math.log(2);
                if (Math.abs(centsDiff) < HARMONIC_TOLERANCE_CENTS) {
                    return i;
                }
            }
        }
        return -1;
    }
}
