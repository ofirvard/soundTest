# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

A JavaFX desktop app that listens to the microphone, detects musical notes/chords via FFT pitch
detection, and displays them as staff notation combined with harmonica hole numbers for a
Richter-tuned 10-hole diatonic harmonica. It can also import a `.txt` "tab" song (hole numbers,
optionally with lyrics) and quiz the player by comparing what they play against it.

## Build and run

```
mvn compile
mvn exec:java          # runs com.soundtest.Main
mvn package             # produces target/soundtest.jar
mvn test                # JUnit 5 tests in src/test/java
```

Tests cover the non-UI logic: `PitchDetectorTest` feeds synthetic sine waves/chords (with
overtones) straight into `PitchDetector.detect`, so it needs no microphone; `HarmonicaTest`,
`NoteUtilsTest` and `SongParserTest` cover hole mapping, note conversion and song-file parsing.
`NoteDisplayApp` (JavaFX/WebView) and `AudioCapture` have no tests. Keep new logic out of
`NoteDisplayApp` where possible so it stays testable, as was done with `SongParser`.

Always launch through `com.soundtest.Main`, not `NoteDisplayApp` directly — launching a
`javafx.application.Application` subclass directly (plain `java` command, IDE run button) makes
the JVM require JavaFX on the module-path and fail with "JavaFX runtime components are missing"
even though the jars are present via Maven. `Main.main` just delegates to `NoteDisplayApp.main`,
which avoids that check.

## Architecture

### Audio → note pipeline (plain Java, no JavaFX dependency until the last step)

`AudioCapture` opens the default mic (`TargetDataLine`), trying mono then stereo across a list of
candidate sample rates until the system supports one. `NoteReader` pulls fixed-size hops
(`HOP_SIZE=2048`) from the line into a sliding `FFT_SIZE=4096` window (50% overlap) and feeds each
window to `PitchDetector`. `FFT` is a thin wrapper around JTransforms' `DoubleFFT_1D` with cached
per-size plans.

`PitchDetector` is the core DSP: windows the signal (Hann), FFTs it, picks parabolic-interpolated
spectral peaks above a relative magnitude threshold, then walks peaks loudest-first and accepts a
peak as a new fundamental only if it isn't explained as a harmonic of an already-accepted
fundamental (with a subharmonic-correction pass so an under-detected true fundamental can displace
a harmonic that was wrongly accepted first). This is a heuristic polyphonic approach, not full
transcription — tuned for clean chords with a handful of simultaneous notes. `NoteUtils` converts
frequencies to note names (12-TET, A4=440Hz) and back, and to VexFlow's `"c#/5"` key format.

### Harmonica model

`HarmonicaKey` is the 12 keys a Richter harmonica comes in, each defined by its root frequency.
`Harmonica` builds all playable holes (blow/draw, including bent notes) for a given key from a
single half-step-offset tuning table (`TUNING`) that's shared across all keys — only the root
frequency changes. `HarmonicaHole` pairs a hole number (positive=blow, negative=draw, matching
standard tab notation like `-4`) and `Bend` with the resulting note/frequency. `Harmonica.closestHole`
matches a detected frequency to the nearest hole within tolerance (used for live play/test);
`Harmonica.byNumber` looks up the un-bent hole for a given tab number (used for song import, which
specifies holes directly rather than frequencies).

### UI and JS bridge (`NoteDisplayApp`)

The staff notation itself is rendered by VexFlow running inside a JavaFX `WebView`
(`src/main/resources/notation.html` + bundled `vexflow.js`), not by any Java drawing code. Java
drives it through the private `callJs(webEngine, function, args...)` helper in `NoteDisplayApp`,
which grabs `window` as a `JSObject` and calls `window.call(function, args)` — arguments are passed
as plain Java values, not script text. The one exception is the bulk `appendEntries` payload, which
`playHoles` hand-builds as a JSON string (there's no JSON library dependency in this project — see
`jsonEscape`) and the JS side `JSON.parse`s. The JS side exposes `window.<fn>` entry
points (`appendEntry`, `appendEntries`, `clearEntries`, `startTest`, `stopTest`, `testNote`,
`setSpacing`, `setNoteSize`, `setAnnotationSize`, `setShowHoles`, `setShowLetters`) that `NoteDisplayApp`
calls; there is no JS→Java callback direction.

Key invariant: all WebEngine/JS calls must happen on the JavaFX Application Thread. Audio capture
and note detection run on a background daemon thread (`runCaptureLoop`, started from `startRecording`/
`startTest`) and must marshal back via `Platform.runLater` before calling `callJs` — see
`onNotesRecorded`/`onNotesTested`. A capture thread is stopped by closing its `TargetDataLine`
(`stopRecording`/`stopTest`); `NoteReader.readNext` then returns null, which ends `runCaptureLoop`.
A closed line's `read` typically returns 0 rather than -1, so `readNext` must keep its
`line.isOpen()` check or the thread spins forever. Likewise, anything that blocks on native OS calls (e.g.
`java.awt.Desktop.edit`/`open`, used by the song list's edit icon) must run on its own background
thread and never on the FX thread, since those calls can block synchronously underneath.

`notation.html`'s `render()` rebuilds the entire SVG from scratch (`container.innerHTML = ''` plus
redrawing every stave/note), so it's O(n) in the number of entries currently on the staff — calling
it once per note during a bulk import is O(n²) overall. That's why live recording/testing append one
note at a time via `appendEntry` (which both renders and scrolls to the bottom to keep the newest
note visible), while song import batches all notes into a single `appendEntries` call that renders
once and then scrolls to the top.

Each note/chord's VexFlow annotations stack independently: hole numbers (TOP-justified), note
letters (BOTTOM-justified), and — for an imported song with lyrics — a per-note lyric syllable
(also BOTTOM-justified, below the letters) all stack via VexFlow's own modifier-context bookkeeping
rather than any manual vertical offset math.

### Song file format

A song `.txt` file is one staff line per text line, each a whitespace-separated list of harmonica
hole numbers (e.g. `4 -4 5 6 5 -4 4`, matching the `±N` tab notation also used by `HarmonicaHole`).
A line of plain text immediately following a hole-number line is treated as that line's lyrics, one
word per hole by position; a hyphen inside a word splits it across consecutive holes (`a-mong` →
one syllable per note) and the hyphen is kept in the UI so the split reads as one word. Parsing
lives in `SongParser` (`parse`/`parseHoleLine`/`parseLyricLine`, producing `SongParser.SongLine`);
`NoteDisplayApp.loadSongFile` only reads the file and hands the text to it.

### Settings persistence

All user-adjustable settings (harmonica key, note spacing, note scale, annotation size,
hole/letter-name visibility toggles, default import folder, song-list divider position, window
size) persist across runs via `java.util.prefs.Preferences`, not a config file.
