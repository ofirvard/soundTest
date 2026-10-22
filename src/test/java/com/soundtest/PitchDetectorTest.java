package com.soundtest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PitchDetectorTest {

    private static final int FFT_SIZE = 4096;
    private static final double SAMPLE_RATE = 44100.0;

    private final PitchDetector detector = new PitchDetector(FFT_SIZE, SAMPLE_RATE);

    /** Sums sines; args alternate frequencyHz, amplitude. Each partial gets a distinct phase so
     * the test doesn't depend on every component starting at zero together. */
    private static double[] signal(double... freqAmpPairs) {
        double[] samples = new double[FFT_SIZE];
        for (int p = 0; p < freqAmpPairs.length; p += 2) {
            double freq = freqAmpPairs[p];
            double amp = freqAmpPairs[p + 1];
            double phase = p * 0.7;
            for (int i = 0; i < FFT_SIZE; i++) {
                samples[i] += amp * Math.sin(2 * Math.PI * freq * i / SAMPLE_RATE + phase);
            }
        }
        return samples;
    }

    private static double freq(String name, int octave) {
        return NoteUtils.noteToFrequency(name, octave);
    }

    private List<String> detectNames(double[] samples) {
        return detector.detect(samples).stream().map(DetectedNote::name).toList();
    }

    @Test
    void singleSineIsDetected() {
        List<DetectedNote> notes = detector.detect(signal(440.0, 0.5));
        assertEquals(1, notes.size());
        assertEquals("A4", notes.get(0).name());
        assertEquals(440.0, notes.get(0).frequencyHz(), 1.0);
    }

    @Test
    void singleSinesAcrossHarmonicaRange() {
        String[][] notes = {{"C", "4"}, {"G", "4"}, {"D", "5"}, {"F#", "5"}, {"B", "6"}, {"C", "7"}};
        for (String[] note : notes) {
            String name = note[0];
            int octave = Integer.parseInt(note[1]);
            assertEquals(List.of(name + octave), detectNames(signal(freq(name, octave), 0.5)));
        }
    }

    @Test
    void majorTriadIsDetectedAsThreeNotesInAscendingOrder() {
        double[] chord = signal(freq("C", 4), 0.3, freq("E", 4), 0.3, freq("G", 4), 0.3);
        assertEquals(List.of("C4", "E4", "G4"), detectNames(chord));
    }

    @Test
    void harmonicaStyleDrawChordIsDetected() {
        // Draw 1-2-3 on a C harp: D4, G4, B4.
        double[] chord = signal(freq("D", 4), 0.3, freq("G", 4), 0.3, freq("B", 4), 0.3);
        assertEquals(List.of("D4", "G4", "B4"), detectNames(chord));
    }

    @Test
    void overtonesAreNotReportedAsSeparateNotes() {
        double f0 = freq("A", 3);
        double[] tone = signal(f0, 0.5, 2 * f0, 0.35, 3 * f0, 0.25, 4 * f0, 0.15);
        assertEquals(List.of("A3"), detectNames(tone));
    }

    @Test
    void quieterFundamentalStillWinsOverLouderSecondHarmonic() {
        double f0 = freq("G", 4);
        double[] tone = signal(f0, 0.3, 2 * f0, 0.45, 3 * f0, 0.2);
        assertEquals(List.of("G4"), detectNames(tone));
    }

    @Test
    void silenceAndVeryQuietInputReturnNothing() {
        assertTrue(detector.detect(new double[FFT_SIZE]).isEmpty());
        assertTrue(detector.detect(signal(440.0, 0.01)).isEmpty());
    }

    @Test
    void lastRmsReflectsMostRecentInput() {
        detector.detect(signal(440.0, 0.5));
        assertEquals(0.5 / Math.sqrt(2), detector.lastRms(), 0.01);
        detector.detect(new double[FFT_SIZE]);
        assertEquals(0.0, detector.lastRms(), 1e-12);
    }

    @Test
    void frequenciesOutsideMusicalRangeAreIgnored() {
        assertTrue(detector.detect(signal(6000.0, 0.5)).isEmpty());
    }
}
