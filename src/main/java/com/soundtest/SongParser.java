package com.soundtest;

import java.util.ArrayList;
import java.util.List;

/**
 * Parses a song file listing harmonica hole numbers, one staff line per text line. A pure-text
 * line immediately following a hole-number line is treated as that line's lyrics, one word per
 * hole by position (e.g. "7 -7 -6 6 -5" followed by "Fly me to the moon"); a hyphen inside a word
 * splits it across consecutive holes instead (e.g. "a-mong" lands its two syllables on the next
 * two holes).
 */
final class SongParser {

    /** One staff line's worth of hole numbers, with an optional lyric word aligned to each hole
     * by index (empty if the file had no lyric line under this line's holes, or shorter than
     * {@code holes} if the lyric line had fewer words than there are holes). */
    record SongLine(List<Integer> holes, List<String> words) {}

    private SongParser() {
    }

    static List<SongLine> parse(String text) {
        List<SongLine> lines = new ArrayList<>();
        String[] rawLines = text.split("\\r?\\n");
        for (int i = 0; i < rawLines.length; i++) {
            List<Integer> holeNumbers = parseHoleLine(rawLines[i]);
            if (holeNumbers.isEmpty()) {
                continue;
            }
            List<String> words = List.of();
            if (i + 1 < rawLines.length) {
                String nextLine = rawLines[i + 1];
                if (!nextLine.isBlank() && parseHoleLine(nextLine).isEmpty()) {
                    words = parseLyricLine(nextLine);
                    i++;
                }
            }
            lines.add(new SongLine(holeNumbers, words));
        }
        return lines;
    }

    /** Parses a line as hole numbers only if every whitespace-separated token on it is an
     * integer; returns an empty list for a blank line or a line containing any non-numeric token
     * (e.g. a lyric line), so callers can tell hole lines and lyric lines apart. */
    static List<Integer> parseHoleLine(String rawLine) {
        List<Integer> holeNumbers = new ArrayList<>();
        for (String token : rawLine.split("\\s+")) {
            if (token.isBlank()) {
                continue;
            }
            try {
                holeNumbers.add(Integer.parseInt(token));
            } catch (NumberFormatException e) {
                return List.of();
            }
        }
        return holeNumbers;
    }

    /** Splits a lyric line into one word-unit per note: whitespace-separated words, further split
     * on any hyphen so a hyphenated word's syllables each land on their own note (e.g. "a-mong"
     * becomes "a-", "-mong"). A hyphen is re-added between a word's own syllables (but not
     * between separate words) so the UI shows they belong together. */
    static List<String> parseLyricLine(String rawLine) {
        List<String> words = new ArrayList<>();
        for (String token : rawLine.trim().split("\\s+")) {
            List<String> syllables = new ArrayList<>();
            for (String part : token.split("-")) {
                if (!part.isEmpty()) {
                    syllables.add(part);
                }
            }
            for (int i = 0; i < syllables.size(); i++) {
                String prefix = i > 0 ? "-" : "";
                String suffix = i < syllables.size() - 1 ? "-" : "";
                words.add(prefix + syllables.get(i) + suffix);
            }
        }
        return words;
    }
}
