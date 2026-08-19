package com.soundtest;

/**
 * One playable hole on a harmonica of a specific key: a positive {@code number} is blow,
 * negative is draw (e.g. {@code -2} is "draw 2"), matching standard harmonica tab notation.
 */
record HarmonicaHole(int number, Bend bend, String noteName, double frequencyHz) {

    String holeString() {
        return number + bend.toString();
    }
}
