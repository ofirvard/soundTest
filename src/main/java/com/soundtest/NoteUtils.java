package com.soundtest;

/** Converts frequencies to musical note names using 12-tone equal temperament, A4 = 440 Hz. */
final class NoteUtils {

    private static final String[] NAMES =
            {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};

    private NoteUtils() {
    }

    static String frequencyToNote(double freqHz) {
        int midi = (int) Math.round(midiNumber(freqHz));
        int noteIndex = ((midi % 12) + 12) % 12;
        int octave = midi / 12 - 1;
        return NAMES[noteIndex] + octave;
    }

    /** Inverse of {@link #frequencyToNote}: the frequency of a named note (sharps only, e.g. "C#") in a given octave. */
    static double noteToFrequency(String name, int octave) {
        int noteIndex = -1;
        for (int i = 0; i < NAMES.length; i++) {
            if (NAMES[i].equals(name)) {
                noteIndex = i;
                break;
            }
        }
        if (noteIndex < 0) {
            throw new IllegalArgumentException("Unknown note name: " + name);
        }
        int midi = (octave + 1) * 12 + noteIndex;
        return 440.0 * Math.pow(2, (midi - 69) / 12.0);
    }

    /** Converts a note name like "C#5" (as produced by {@link #frequencyToNote}) into VexFlow's
     * "c#/5" stave-key notation. */
    static String toVexFlowKey(String noteName) {
        int i = 1;
        if (i < noteName.length() && noteName.charAt(i) == '#') {
            i++;
        }
        String letterAndAccidental = noteName.substring(0, i).toLowerCase();
        String octave = noteName.substring(i);
        return letterAndAccidental + "/" + octave;
    }

    private static double midiNumber(double freqHz) {
        return 69.0 + 12.0 * (Math.log(freqHz / 440.0) / Math.log(2));
    }
}
