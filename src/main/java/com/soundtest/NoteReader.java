package com.soundtest;

import java.util.List;
import javax.sound.sampled.TargetDataLine;

/** Pulls hops of audio from a line and turns them into detected notes via a sliding FFT window. */
final class NoteReader {

    private static final int FFT_SIZE = 4096;
    private static final int HOP_SIZE = 2048; // 50% overlap between analysis windows

    private final TargetDataLine line;
    private final PitchDetector detector;
    private final int channels;
    private final int frameSize; // bytes per frame (2 bytes/channel for 16-bit PCM)
    private final double[] window = new double[FFT_SIZE];
    private final byte[] hopBytes;
    private final double[] hopSamples = new double[HOP_SIZE];

    NoteReader(TargetDataLine line) {
        this.line = line;
        this.detector = new PitchDetector(FFT_SIZE, line.getFormat().getSampleRate());
        this.channels = line.getFormat().getChannels();
        this.frameSize = line.getFormat().getFrameSize();
        this.hopBytes = new byte[HOP_SIZE * frameSize];
    }

    /** Blocks until one hop of audio has been captured. Returns null once the line is closed. */
    List<DetectedNote> readNext() {
        int bytesRead = 0;
        while (bytesRead < hopBytes.length) {
            // A closed line typically returns 0 (not -1) forever, so also check isOpen() or this
            // loop would spin at full CPU after Stop.
            int n = line.read(hopBytes, bytesRead, hopBytes.length - bytesRead);
            if (n < 0 || !line.isOpen()) {
                return null;
            }
            bytesRead += n;
        }

        for (int i = 0; i < HOP_SIZE; i++) {
            int frameOffset = i * frameSize;
            int sum = 0;
            for (int c = 0; c < channels; c++) {
                int byteOffset = frameOffset + c * 2;
                int lo = hopBytes[byteOffset] & 0xFF;
                int hi = hopBytes[byteOffset + 1];
                sum += (short) ((hi << 8) | lo);
            }
            hopSamples[i] = (sum / (double) channels) / 32768.0;
        }

        System.arraycopy(window, HOP_SIZE, window, 0, FFT_SIZE - HOP_SIZE);
        System.arraycopy(hopSamples, 0, window, FFT_SIZE - HOP_SIZE, HOP_SIZE);

        return detector.detect(window);
    }

    double lastRms() {
        return detector.lastRms();
    }
}
