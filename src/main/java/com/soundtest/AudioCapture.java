package com.soundtest;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Line;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

/** Opens the default microphone in the first commonly supported capture format. */
final class AudioCapture {

    // Common capture rates, tried in order until one is supported by the system's mixer.
    private static final float[] CANDIDATE_SAMPLE_RATES = {44100f, 48000f, 22050f, 16000f, 11025f, 8000f};

    private AudioCapture() {
    }

    static TargetDataLine open() throws LineUnavailableException {
        AudioFormat format = findSupportedFormat();
        if (format == null) {
            printDiagnostics();
            throw new LineUnavailableException("No microphone line available in any common format.");
        }
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        TargetDataLine line;
        try {
            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(format);
        } catch (LineUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // getLine()/open() can also fail with an unchecked IllegalArgumentException or
            // SecurityException (e.g. a line matching `format` can't actually be instantiated, or
            // the JVM lacks audio permission) rather than the documented checked exception.
            throw new LineUnavailableException("Could not open microphone line: " + e.getMessage());
        }
        try {
            line.start();
        } catch (RuntimeException e) {
            // The line was successfully opened above but failed to start (e.g. grabbed by
            // another process in between) -- close it so it isn't leaked, since the caller only
            // ever sees the exception, never the half-opened line, to clean up itself.
            line.close();
            throw new LineUnavailableException("Could not start microphone line: " + e.getMessage());
        }
        return line;
    }

    // Mono is tried first (cheapest to process), but many Windows capture devices only
    // expose stereo at the Java Sound layer, so stereo is tried as a fallback per rate.
    private static final int[] CANDIDATE_CHANNELS = {1, 2};

    private static AudioFormat findSupportedFormat() {
        for (int channels : CANDIDATE_CHANNELS) {
            for (float rate : CANDIDATE_SAMPLE_RATES) {
                AudioFormat format = new AudioFormat(rate, 16, channels, true, false);
                if (AudioSystem.isLineSupported(new DataLine.Info(TargetDataLine.class, format))) {
                    return format;
                }
            }
        }
        return null;
    }

    private static void printDiagnostics() {
        System.err.println("Available mixers and the capture formats they report:");
        for (Mixer.Info mixerInfo : AudioSystem.getMixerInfo()) {
            Mixer mixer = AudioSystem.getMixer(mixerInfo);
            Line.Info[] targetLineInfos = mixer.getTargetLineInfo();
            if (targetLineInfos.length == 0) {
                continue;
            }
            System.err.println("- " + mixerInfo.getName() + " (" + mixerInfo.getDescription() + ")");
            for (Line.Info lineInfo : targetLineInfos) {
                if (lineInfo instanceof DataLine.Info dataLineInfo) {
                    for (AudioFormat supported : dataLineInfo.getFormats()) {
                        System.err.println("    " + supported);
                    }
                }
            }
        }
    }
}
