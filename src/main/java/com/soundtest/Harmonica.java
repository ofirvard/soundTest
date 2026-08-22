package com.soundtest;

import java.util.ArrayList;
import java.util.List;

/**
 * All playable holes of a standard Richter-tuned 10-hole diatonic harmonica in a given key.
 *
 * <p>The tuning table below is the standard Richter layout expressed as half-step offsets from
 * hole 4 blow (the key's root note): the same table applies to every key, only the root
 * frequency changes. Holes 1-10 blow are positive, 1-10 draw are negative (e.g. {@code -2} is
 * "draw 2"), matching standard harmonica tab notation.
 */
final class Harmonica {

    private record TuningEntry(int hole, Bend bend, int halfSteps) {
    }

    private static final List<TuningEntry> TUNING = List.of(
            new TuningEntry(1, Bend.NONE, -12),
            new TuningEntry(2, Bend.NONE, -8),
            new TuningEntry(3, Bend.NONE, -5),
            new TuningEntry(4, Bend.NONE, 0),
            new TuningEntry(5, Bend.NONE, 4),
            new TuningEntry(6, Bend.NONE, 7),
            new TuningEntry(7, Bend.NONE, 12),
            new TuningEntry(8, Bend.NONE, 16),
            new TuningEntry(8, Bend.HALF_STEP, 15),
            new TuningEntry(9, Bend.NONE, 19),
            new TuningEntry(9, Bend.HALF_STEP, 18),
            new TuningEntry(10, Bend.NONE, 24),
            new TuningEntry(10, Bend.HALF_STEP, 23),
            new TuningEntry(10, Bend.WHOLE_STEP, 22),
            new TuningEntry(-1, Bend.NONE, -10),
            new TuningEntry(-1, Bend.HALF_STEP, -11),
            new TuningEntry(-2, Bend.NONE, -5),
            new TuningEntry(-2, Bend.HALF_STEP, -6),
            new TuningEntry(-2, Bend.WHOLE_STEP, -7),
            new TuningEntry(-3, Bend.NONE, -1),
            new TuningEntry(-3, Bend.HALF_STEP, -2),
            new TuningEntry(-3, Bend.WHOLE_STEP, -3),
            new TuningEntry(-3, Bend.STEP_AND_A_HALF, -4),
            new TuningEntry(-4, Bend.NONE, 2),
            new TuningEntry(-4, Bend.HALF_STEP, 1),
            new TuningEntry(-5, Bend.NONE, 5),
            new TuningEntry(-6, Bend.NONE, 9),
            new TuningEntry(-6, Bend.HALF_STEP, 8),
            new TuningEntry(-7, Bend.NONE, 11),
            new TuningEntry(-8, Bend.NONE, 14),
            new TuningEntry(-9, Bend.NONE, 17),
            new TuningEntry(-10, Bend.NONE, 21));

    // A detected frequency must be within this fraction of a hole's frequency to match it.
    private static final double MATCH_TOLERANCE = 0.015;

    private final HarmonicaKey key;
    private final List<HarmonicaHole> holes;

    Harmonica(HarmonicaKey key) {
        this.key = key;
        this.holes = new ArrayList<>();
        for (TuningEntry entry : TUNING) {
            double freq = key.rootFrequencyHz() * Math.pow(2, entry.halfSteps() / 12.0);
            holes.add(new HarmonicaHole(entry.hole(), entry.bend(), NoteUtils.frequencyToNote(freq), freq));
        }
    }

    HarmonicaKey key() {
        return key;
    }

    /** The un-bent hole matching the given number (e.g. 4 for blow 4, -4 for draw 4), or null if
     * this harmonica has no such hole. */
    HarmonicaHole byNumber(int number) {
        for (HarmonicaHole hole : holes) {
            if (hole.number() == number && hole.bend() == Bend.NONE) {
                return hole;
            }
        }
        return null;
    }

    /** The hole whose frequency is closest to freqHz, or null if none is within tolerance. */
    HarmonicaHole closestHole(double freqHz) {
        HarmonicaHole closest = null;
        for (HarmonicaHole hole : holes) {
            if (closest == null || Math.abs(hole.frequencyHz() - freqHz) < Math.abs(closest.frequencyHz() - freqHz)) {
                closest = hole;
            }
        }
        if (closest == null || Math.abs(closest.frequencyHz() - freqHz) > closest.frequencyHz() * MATCH_TOLERANCE) {
            return null;
        }
        return closest;
    }
}
