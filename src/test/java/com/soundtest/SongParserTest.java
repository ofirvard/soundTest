package com.soundtest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.soundtest.SongParser.SongLine;
import java.util.List;
import org.junit.jupiter.api.Test;

class SongParserTest {

    @Test
    void holeOnlyLinesBecomeOneSongLineEach() {
        List<SongLine> lines = SongParser.parse("4 -4 5 6\n5 -4 4\n");
        assertEquals(List.of(
                new SongLine(List.of(4, -4, 5, 6), List.of()),
                new SongLine(List.of(5, -4, 4), List.of())), lines);
    }

    @Test
    void lyricLineAttachesToPrecedingHoleLine() {
        List<SongLine> lines = SongParser.parse("7 -7 -6 6 -5\nFly me to the moon\n6 -6\n");
        assertEquals(List.of(
                new SongLine(List.of(7, -7, -6, 6, -5), List.of("Fly", "me", "to", "the", "moon")),
                new SongLine(List.of(6, -6), List.of())), lines);
    }

    @Test
    void textNotFollowingAHoleLineIsIgnored() {
        List<SongLine> lines = SongParser.parse("My Song Title\n\n4 5\nla la\nextra text\n");
        assertEquals(List.of(new SongLine(List.of(4, 5), List.of("la", "la"))), lines);
    }

    @Test
    void blankLineBetweenHolesAndTextMeansNoLyrics() {
        List<SongLine> lines = SongParser.parse("4 5\n\nla la\n");
        assertEquals(List.of(new SongLine(List.of(4, 5), List.of())), lines);
    }

    @Test
    void handlesCrlfAndExtraWhitespace() {
        List<SongLine> lines = SongParser.parse("  4   -4\t5 \r\n  one two  three \r\n");
        assertEquals(List.of(new SongLine(List.of(4, -4, 5), List.of("one", "two", "three"))), lines);
    }

    @Test
    void emptyInputHasNoLines() {
        assertTrue(SongParser.parse("").isEmpty());
        assertTrue(SongParser.parse("\n\n  \n").isEmpty());
    }

    @Test
    void holeLineRequiresEveryTokenToBeAnInteger() {
        assertEquals(List.of(4, -4, 10), SongParser.parseHoleLine("4 -4 10"));
        assertTrue(SongParser.parseHoleLine("4 -4 x").isEmpty());
        assertTrue(SongParser.parseHoleLine("4'").isEmpty());
        assertTrue(SongParser.parseHoleLine("   ").isEmpty());
    }

    @Test
    void hyphenatedWordsSplitIntoMarkedSyllables() {
        assertEquals(List.of("a-", "-mong", "the"), SongParser.parseLyricLine("a-mong the"));
        assertEquals(List.of("beau-", "-ti-", "-ful"), SongParser.parseLyricLine("beau-ti-ful"));
    }

    @Test
    void strayHyphensDoNotProduceEmptySyllables() {
        assertEquals(List.of("well", "done"), SongParser.parseLyricLine("well - done"));
        assertEquals(List.of("a-", "-b"), SongParser.parseLyricLine("a--b"));
        assertEquals(List.of("end"), SongParser.parseLyricLine("end-"));
    }
}
