package com.soundtest;

/** The 12 keys a standard Richter-tuned 10-hole diatonic harmonica comes in. */
enum HarmonicaKey {
    C("C", "C", 5),
    D_FLAT("Db", "C#", 5),
    D("D", "D", 5),
    E_FLAT("Eb", "D#", 5),
    E("E", "E", 5),
    F("F", "F", 5),
    F_SHARP("F#", "F#", 5),
    G("G", "G", 4),
    A_FLAT("Ab", "G#", 4),
    A("A", "A", 4),
    B_FLAT("Bb", "A#", 4),
    B("B", "B", 4);

    private final String displayName;
    private final double rootFrequencyHz;

    HarmonicaKey(String displayName, String rootNoteName, int rootOctave) {
        this.displayName = displayName;
        this.rootFrequencyHz = NoteUtils.noteToFrequency(rootNoteName, rootOctave);
    }

    /** Frequency of hole 4 blow (halfSteps=0 in the tuning table) for this key. */
    double rootFrequencyHz() {
        return rootFrequencyHz;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
