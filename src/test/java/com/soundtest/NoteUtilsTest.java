package com.soundtest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class NoteUtilsTest {

    private static final String[] NAMES = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};

    @Test
    void referencePitches() {
        assertEquals("A4", NoteUtils.frequencyToNote(440.0));
        assertEquals("C4", NoteUtils.frequencyToNote(261.63));
        assertEquals("A0", NoteUtils.frequencyToNote(27.5));
        assertEquals("C8", NoteUtils.frequencyToNote(4186.01));
        assertEquals(440.0, NoteUtils.noteToFrequency("A", 4), 1e-9);
        assertEquals(261.63, NoteUtils.noteToFrequency("C", 4), 0.01);
    }

    @Test
    void roundsToNearestSemitone() {
        double a4 = 440.0;
        assertEquals("A4", NoteUtils.frequencyToNote(a4 * Math.pow(2, 40 / 1200.0)));
        assertEquals("A4", NoteUtils.frequencyToNote(a4 * Math.pow(2, -40 / 1200.0)));
        assertEquals("A#4", NoteUtils.frequencyToNote(a4 * Math.pow(2, 60 / 1200.0)));
        assertEquals("G#4", NoteUtils.frequencyToNote(a4 * Math.pow(2, -60 / 1200.0)));
    }

    @Test
    void octaveBoundaryBetweenBAndC() {
        assertEquals("B3", NoteUtils.frequencyToNote(NoteUtils.noteToFrequency("B", 3)));
        assertEquals("C4", NoteUtils.frequencyToNote(NoteUtils.noteToFrequency("C", 4)));
    }

    @Test
    void roundTripsEveryNoteAcrossOctaves() {
        for (int octave = 1; octave <= 7; octave++) {
            for (String name : NAMES) {
                double freq = NoteUtils.noteToFrequency(name, octave);
                assertEquals(name + octave, NoteUtils.frequencyToNote(freq));
            }
        }
    }

    @Test
    void unknownNoteNameThrows() {
        assertThrows(IllegalArgumentException.class, () -> NoteUtils.noteToFrequency("Db", 4));
        assertThrows(IllegalArgumentException.class, () -> NoteUtils.noteToFrequency("H", 4));
    }

    @Test
    void vexFlowKeyFormat() {
        assertEquals("a/4", NoteUtils.toVexFlowKey("A4"));
        assertEquals("c#/5", NoteUtils.toVexFlowKey("C#5"));
        assertEquals("g/10", NoteUtils.toVexFlowKey("G10"));
    }
}
