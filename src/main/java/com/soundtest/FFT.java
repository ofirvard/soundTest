package com.soundtest;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jtransforms.fft.DoubleFFT_1D;

/** In-place complex FFT backed by JTransforms. Array length must be a power of two. */
final class FFT {

    // DoubleFFT_1D precomputes twiddle-factor tables per size, so plans are cached and
    // reused across calls (PitchDetector calls transform() once per audio frame).
    private static final ConcurrentMap<Integer, DoubleFFT_1D> PLANS = new ConcurrentHashMap<>();

    private FFT() {
    }

    static void transform(double[] re, double[] im) {
        int n = re.length;
        if (n != im.length || (n & (n - 1)) != 0) {
            throw new IllegalArgumentException("Array length must be a power of two");
        }

        double[] interleaved = new double[2 * n];
        for (int i = 0; i < n; i++) {
            interleaved[2 * i] = re[i];
            interleaved[2 * i + 1] = im[i];
        }

        PLANS.computeIfAbsent(n, DoubleFFT_1D::new).complexForward(interleaved);

        for (int i = 0; i < n; i++) {
            re[i] = interleaved[2 * i];
            im[i] = interleaved[2 * i + 1];
        }
    }
}
