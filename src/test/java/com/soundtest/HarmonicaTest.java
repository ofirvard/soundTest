package com.soundtest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class HarmonicaTest {

    // Standard Richter tuning for a C harmonica, unbent holes only.
    private static final Map<Integer, String> C_HARP = Map.ofEntries(
            Map.entry(1, "C4"), Map.entry(2, "E4"), Map.entry(3, "G4"), Map.entry(4, "C5"),
            Map.entry(5, "E5"), Map.entry(6, "G5"), Map.entry(7, "C6"), Map.entry(8, "E6"),
            Map.entry(9, "G6"), Map.entry(10, "C7"),
            Map.entry(-1, "D4"), Map.entry(-2, "G4"), Map.entry(-3, "B4"), Map.entry(-4, "D5"),
            Map.entry(-5, "F5"), Map.entry(-6, "A5"), Map.entry(-7, "B5"), Map.entry(-8, "D6"),
            Map.entry(-9, "F6"), Map.entry(-10, "A6"));

    private final Harmonica cHarp = new Harmonica(HarmonicaKey.C);

    @Test
    void cHarpUnbentHolesMatchRichterLayout() {
        C_HARP.forEach((number, note) -> {
            HarmonicaHole hole = cHarp.byNumber(number);
            assertNotNull(hole, "hole " + number);
            assertEquals(note, hole.noteName(), "hole " + number);
            assertEquals(Bend.NONE, hole.bend());
        });
    }

    @Test
    void byNumberReturnsNullForMissingHoles() {
        assertNull(cHarp.byNumber(0));
        assertNull(cHarp.byNumber(11));
        assertNull(cHarp.byNumber(-11));
    }

    @ParameterizedTest
    @EnumSource(HarmonicaKey.class)
    void everyKeyIsTheSameLayoutTransposed(HarmonicaKey key) {
        Harmonica harp = new Harmonica(key);
        double root = key.rootFrequencyHz();
        assertEquals(root, harp.byNumber(4).frequencyHz(), 1e-6);
        assertEquals(root / 2, harp.byNumber(1).frequencyHz(), 1e-6);
        assertEquals(root * 2, harp.byNumber(7).frequencyHz(), 1e-6);
        // Draw 2 and blow 3 are the same note on every Richter harmonica.
        assertEquals(harp.byNumber(3).noteName(), harp.byNumber(-2).noteName());
    }

    @Test
    void gHarpIsPitchedBelowC() {
        assertEquals("G4", new Harmonica(HarmonicaKey.G).byNumber(4).noteName());
        assertEquals("C#5", new Harmonica(HarmonicaKey.D_FLAT).byNumber(4).noteName());
    }

    @Test
    void closestHoleFindsUnbentAndBentNotes() {
        assertEquals("4", cHarp.closestHole(NoteUtils.noteToFrequency("C", 5)).holeString());
        assertEquals("-4", cHarp.closestHole(NoteUtils.noteToFrequency("D", 5)).holeString());
        assertEquals("-3'", cHarp.closestHole(NoteUtils.noteToFrequency("A#", 4)).holeString());
        assertEquals("-3\"'", cHarp.closestHole(NoteUtils.noteToFrequency("G#", 4)).holeString());
        assertEquals("10\"", cHarp.closestHole(NoteUtils.noteToFrequency("A#", 6)).holeString());
    }

    @Test
    void closestHoleToleratesSlightDetuning() {
        double a5 = NoteUtils.noteToFrequency("A", 5);
        assertEquals("-6", cHarp.closestHole(a5 * Math.pow(2, 15 / 1200.0)).holeString());
        assertEquals("-6", cHarp.closestHole(a5 * Math.pow(2, -15 / 1200.0)).holeString());
    }

    @Test
    void closestHoleReturnsNullForUnplayableNotes() {
        // D#5 is the one chromatic note missing from the middle octave without overblows.
        assertNull(cHarp.closestHole(NoteUtils.noteToFrequency("D#", 5)));
        assertNull(cHarp.closestHole(100.0));
        assertNull(cHarp.closestHole(5000.0));
    }
}
