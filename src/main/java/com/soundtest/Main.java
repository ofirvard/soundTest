package com.soundtest;

/**
 * Sole entry point for the app. Delegates to {@link NoteDisplayApp} rather than
 * extending {@link javafx.application.Application} itself: launching an Application
 * subclass directly (e.g. via a plain {@code java} command or an IDE run button)
 * makes the JVM demand JavaFX on the module-path and ignore classpath jars,
 * producing "JavaFX runtime components are missing" even though the jars are
 * present via Maven. Routing through this class avoids that check.
 */
public final class Main {

    public static void main(String[] args) {
        NoteDisplayApp.main(args);
    }
}
