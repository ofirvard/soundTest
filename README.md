# soundTest — Harmonica Note Reader

A JavaFX desktop app for practicing the 10-hole diatonic (Richter-tuned) harmonica. It listens to
your microphone, detects the notes and chords you play, and writes them onto a music staff with the
matching harmonica hole numbers. You can also load a song written as harmonica tab and practice it,
with the app checking what you play against the song.

## Features

- **Record** — live pitch detection from the microphone, drawn as staff notation as you play.
  Handles single notes and simple chords.
- **Harmonica holes** — each note is labeled with its hole number (`4` = blow, `-4` = draw),
  including bent notes, for any of the 12 harmonica keys.
- **Songs** — import a `.txt` tab file (optionally with lyrics) and see it as notation, holes, note
  letters and lyrics.
- **Practice** — play along with a loaded song and have each note checked as you go.
- **Song list** — a side panel listing the songs in your import folder; click one to load it, or
  use ✎ to open it in your text editor.
- **Adjustable display** — harmonica key, note spacing, note size, label size, and toggles for
  hole numbers and note letters. All settings are remembered between runs.

## Requirements

- Java 17 or newer
- Maven 3
- A microphone (for Record and Practice)

JavaFX and the other dependencies are pulled in by Maven; nothing needs to be installed separately.

## Build and run

```bash
mvn compile
```

```bash
mvn exec:java
```

Run the tests:

```bash
mvn test
```

> If you start it from an IDE, run `com.soundtest.Main` rather than `NoteDisplayApp`. Launching the
> JavaFX `Application` class directly fails with "JavaFX runtime components are missing".

## Song file format

A song is a plain `.txt` file. Each line of hole numbers becomes one line of staff; a line of words
right after it is used as lyrics, one word per hole. Use a hyphen to spread a word over several
notes.

```text
4 4 6 6 -6 -6 6
Twin-kle twin-kle lit-tle star
-5 -5 5 5 -4 -4 4
How I won-der what you are
```

Positive numbers are blow notes, negative numbers are draw notes. Lyrics are optional.

## How it works

1. `AudioCapture` opens the default microphone.
2. `NoteReader` feeds overlapping 4096-sample windows to `PitchDetector`.
3. `PitchDetector` runs an FFT (via JTransforms), finds spectral peaks, and separates fundamentals
   from their harmonics to find the notes being played.
4. `Harmonica` matches each detected frequency to the closest hole for the selected key.
5. The staff is drawn by [VexFlow](https://www.vexflow.com/) inside a JavaFX `WebView`.

See [CLAUDE.md](CLAUDE.md) for a more detailed architecture overview.

## Project layout

```text
src/main/java/com/soundtest/   application code (audio, pitch detection, harmonica model, UI)
src/main/resources/            notation.html, bundled vexflow.js, dark theme
src/test/java/com/soundtest/   JUnit 5 tests for the non-UI logic
```
