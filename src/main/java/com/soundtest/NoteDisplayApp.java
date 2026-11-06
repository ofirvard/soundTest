package com.soundtest;

import com.soundtest.SongParser.SongLine;
import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Worker;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Slider;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Popup;
import javafx.stage.Stage;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import netscape.javascript.JSObject;

/**
 * Minimal desktop UI: listens on the default microphone and renders each distinct note (or
 * chord) played onto a musical staff (via VexFlow, embedded in a WebView), annotated with its
 * letter name(s) and the harmonica hole(s) to play it on for a chosen key. History accumulates
 * until the Clear button is pressed.
 */
public final class NoteDisplayApp extends Application {

    private static final String CONTROL_STYLE = "-fx-background-color: #2e2e2e; -fx-text-fill: #e8e8e8;";
    private static final String TOGGLE_SELECTED_STYLE = "-fx-background-color: #3f7fbf; -fx-text-fill: #ffffff;";
    // Shown in place of a hole number when no hole on the current harmonica matches a note.
    private static final String NO_HOLE_LABEL = "–";
    // Positive is blow, negative is draw, matching standard harmonica tab notation.
    private static final int[] DEMO_HOLES = {4, -4, 5, 6, 5, -4, 4};

    private static final Preferences PREFS = Preferences.userNodeForPackage(NoteDisplayApp.class);
    private static final String PREF_IMPORT_FOLDER = "importFolder";
    private static final String PREF_KEY = "harmonicaKey";
    private static final String PREF_SPACING = "noteSpacing";
    private static final String PREF_NOTE_SCALE = "noteScale";
    private static final String PREF_ANNOTATION_SIZE = "annotationSize";
    private static final String PREF_SHOW_HOLES = "showHoles";
    private static final String PREF_SHOW_LETTERS = "showLetters";
    private static final String PREF_DIVIDER_POSITION = "dividerPosition";
    private static final String PREF_WINDOW_WIDTH = "windowWidth";
    private static final String PREF_WINDOW_HEIGHT = "windowHeight";

    // Values a fresh install starts with, and what the settings popup's Default button resets to.
    // Must match notation.html's own initial JS state.
    private static final HarmonicaKey DEFAULT_HARMONICA_KEY = HarmonicaKey.C;
    private static final int DEFAULT_SPACING = 80;
    private static final double DEFAULT_NOTE_SCALE = 1.0;
    private static final int DEFAULT_ANNOTATION_SIZE = 12;
    private static final boolean DEFAULT_SHOW_HOLES = true;
    private static final boolean DEFAULT_SHOW_LETTERS = true;
    private static final double DEFAULT_DIVIDER_POSITION = 0.22;
    private static final double DEFAULT_WINDOW_WIDTH = 800;
    private static final double DEFAULT_WINDOW_HEIGHT = 440;

    // Read by the capture thread, written only from the Key ComboBox listener on the FX thread.
    // Persisted across runs via PREFS.
    private volatile Harmonica harmonica =
            new Harmonica(HarmonicaKey.valueOf(PREFS.get(PREF_KEY, DEFAULT_HARMONICA_KEY.name())));

    // Horizontal pixel width per staff note; only touched from the FX thread (spacing slider
    // listener). Must match notation.html's initial STAVE_WIDTH. Persisted across runs via PREFS.
    private int noteSpacing = PREFS.getInt(PREF_SPACING, DEFAULT_SPACING);

    // Multiplier on the default notehead/stem size; only touched from the FX thread (note size
    // slider listener). Must match notation.html's initial NOTE_SCALE. Persisted across runs via
    // PREFS.
    private double noteScale = PREFS.getDouble(PREF_NOTE_SCALE, DEFAULT_NOTE_SCALE);

    // Shared font size (px) for the hole-number and letter-name annotations; only touched from
    // the FX thread (annotation size slider listener). Must match notation.html's initial
    // ANNOTATION_FONT_SIZE. Persisted across runs via PREFS.
    private int annotationSize = PREFS.getInt(PREF_ANNOTATION_SIZE, DEFAULT_ANNOTATION_SIZE);

    // Default directory the Import file chooser opens to; null means let the platform pick its
    // own default. Persisted across runs via PREFS so it only needs to be set once.
    private String importFolder = PREFS.get(PREF_IMPORT_FOLDER, null);

    // Only touched from the FX thread (button handler and window-close handler).
    private TargetDataLine line;

    // Whether the open line (if any) is a Practice-mode listening session rather than a normal
    // recording; only touched from the FX thread (button handlers).
    private boolean testRunning;

    @Override
    public void start(Stage stage) {
        WebView notationView = new WebView();
        notationView.setContextMenuEnabled(false);
        WebEngine webEngine = notationView.getEngine();
        webEngine.load(getClass().getResource("/notation.html").toExternalForm());

        boolean showHoles = PREFS.getBoolean(PREF_SHOW_HOLES, DEFAULT_SHOW_HOLES);
        boolean showLetters = PREFS.getBoolean(PREF_SHOW_LETTERS, DEFAULT_SHOW_LETTERS);

        // notation.html always starts with its own built-in defaults, so persisted settings (from
        // a prior run, or already changed above before the page finished loading) need pushing in
        // once the page script is ready to receive them.
        onPageReady(webEngine, () -> {
            callJs(webEngine, "setSpacing", noteSpacing);
            callJs(webEngine, "setNoteSize", noteScale);
            callJs(webEngine, "setAnnotationSize", annotationSize);
            callJs(webEngine, "setShowHoles", showHoles);
            callJs(webEngine, "setShowLetters", showLetters);
        });

        Label statusLabel = new Label();
        statusLabel.setWrapText(true);
        statusLabel.setStyle("-fx-text-fill: #ff6b6b; -fx-font-size: 14px;");
        statusLabel.setPadding(new Insets(10, 10, 0, 10));
        statusLabel.setManaged(false);
        statusLabel.setVisible(false);

        // Music notation is always shown; these toggles only control the extra hole-number and
        // letter-name annotations layered on top of each note.
        ToggleButton holesToggle = new ToggleButton("Holes");
        holesToggle.setSelected(showHoles);
        holesToggle.setStyle(showHoles ? TOGGLE_SELECTED_STYLE : CONTROL_STYLE);
        holesToggle.selectedProperty().addListener((obs, oldValue, selected) -> {
            holesToggle.setStyle(selected ? TOGGLE_SELECTED_STYLE : CONTROL_STYLE);
            callJs(webEngine, "setShowHoles", selected);
            PREFS.putBoolean(PREF_SHOW_HOLES, selected);
        });

        ToggleButton lettersToggle = new ToggleButton("Notes");
        lettersToggle.setSelected(showLetters);
        lettersToggle.setStyle(showLetters ? TOGGLE_SELECTED_STYLE : CONTROL_STYLE);
        lettersToggle.selectedProperty().addListener((obs, oldValue, selected) -> {
            lettersToggle.setStyle(selected ? TOGGLE_SELECTED_STYLE : CONTROL_STYLE);
            callJs(webEngine, "setShowLetters", selected);
            PREFS.putBoolean(PREF_SHOW_LETTERS, selected);
        });

        ListView<File> songListView = new ListView<>();
        songListView.getStyleClass().add("song-list");
        songListView.setPlaceholder(new Label("No folder set"));
        songListView.setCellFactory(lv -> new ListCell<>() {
            private final Label nameLabel = new Label();
            private final Region spacer = new Region();
            // A small pencil icon per row (rather than one shared button) so editing a song
            // doesn't require selecting it first. A Button (rather than a Label with a mouse
            // handler) is used because it consumes the mouse-press itself, which stops it from
            // also bubbling up into the ListView's own row-selection handling -- with a Label,
            // the press still selected (and loaded) the row before the click handler ran.
            private final Button editIcon = new Button("✎");
            private final HBox rowBox = new HBox(6, nameLabel, spacer, editIcon);

            {
                HBox.setHgrow(spacer, Priority.ALWAYS);
                rowBox.setAlignment(Pos.CENTER_LEFT);
                // Right padding keeps the edit icon clear of the ListView's vertical scrollbar,
                // which otherwise overlaps the last few pixels of each row when the list overflows.
                rowBox.setPadding(new Insets(0, 8, 0, 0));
                nameLabel.setStyle("-fx-text-fill: #e8e8e8; -fx-font-size: 14px;");
                editIcon.getStyleClass().add("song-edit-icon");
                editIcon.setOnAction(event -> editSongFile(getItem(), statusLabel));
            }

            @Override
            protected void updateItem(File file, boolean empty) {
                super.updateItem(file, empty);
                if (empty || file == null) {
                    setGraphic(null);
                } else {
                    nameLabel.setText(file.getName());
                    setGraphic(rowBox);
                }
            }
        });

        // Loads on a single click (or arrow-key navigation) rather than requiring a double-click,
        // so picking a song is a one-step action.
        songListView
                .getSelectionModel()
                .selectedItemProperty()
                .addListener((obs, oldValue, selected) -> {
                    if (selected != null) {
                        loadSongFile(selected, webEngine, statusLabel);
                    }
                });
        refreshSongList(songListView);

        Label songListLabel = new Label("Songs");
        songListLabel.setStyle("-fx-text-fill: #e8e8e8; -fx-font-weight: bold;");
        VBox leftBox = new VBox(6, songListLabel, songListView);
        leftBox.setPrefWidth(220);
        leftBox.setMinWidth(120);
        leftBox.setStyle("-fx-background-color: #1e1e1e;");
        VBox.setVgrow(songListView, Priority.ALWAYS);

        Button settingsButton = new Button("⚙");
        settingsButton.setStyle(CONTROL_STYLE + "-fx-font-size: 16px;");
        settingsButton.setOnAction(
                event -> openSettingsPopup(settingsButton, webEngine, () -> refreshSongList(songListView)));

        HBox topBar = new HBox(10, holesToggle, lettersToggle, settingsButton);
        topBar.setAlignment(Pos.CENTER_RIGHT);
        topBar.setPadding(new Insets(10));
        topBar.setStyle("-fx-background-color: #1e1e1e;");

        // All four buttons below start disabled until the notation page finishes loading (one
        // shared onPageReady call further down enables them together), so a click can't race
        // appendEntry calls against VexFlow's page script not being parsed yet.
        Button recordButton = new Button("Record");
        recordButton.setStyle(CONTROL_STYLE);
        recordButton.setDisable(true);
        Button testButton = new Button("Practice");
        testButton.setStyle(CONTROL_STYLE);
        testButton.setDisable(true);

        recordButton.setOnAction(event -> {
            if (line == null) {
                if (startRecording(recordButton, testButton, webEngine, statusLabel)) {
                    testButton.setDisable(true);
                }
            } else {
                stopRecording(recordButton);
                testButton.setDisable(false);
            }
        });

        Button demoButton = new Button("Demo");
        demoButton.setStyle(CONTROL_STYLE);
        demoButton.setDisable(true);
        demoButton.setOnAction(event -> playDemo(webEngine));

        Button importButton = new Button("Import");
        importButton.setStyle(CONTROL_STYLE);
        importButton.setDisable(true);
        importButton.setOnAction(event -> importSong(stage, webEngine, statusLabel));

        testButton.setOnAction(event -> {
            if (!testRunning) {
                if (startTest(testButton, recordButton, webEngine, statusLabel)) {
                    testButton.setText("Practicing");
                    recordButton.setDisable(true);
                }
            } else {
                stopTest(webEngine);
                testButton.setText("Practice");
                recordButton.setDisable(false);
            }
        });

        onPageReady(
                webEngine,
                () -> recordButton.setDisable(false),
                () -> demoButton.setDisable(false),
                () -> importButton.setDisable(false),
                () -> testButton.setDisable(false));

        Button clearButton = new Button("Clear");
        clearButton.setStyle(CONTROL_STYLE);
        clearButton.setOnAction(event -> {
            callJs(webEngine, "clearEntries");
            statusLabel.setText("");
            statusLabel.setManaged(false);
            statusLabel.setVisible(false);
        });

        HBox bottomBar = new HBox(10, recordButton, demoButton, importButton, testButton, clearButton);
        bottomBar.setAlignment(Pos.BOTTOM_RIGHT);
        bottomBar.setPadding(new Insets(10));
        bottomBar.setStyle("-fx-background-color: #1e1e1e;");

        VBox centerBox = new VBox(statusLabel, notationView);
        VBox.setVgrow(notationView, Priority.ALWAYS);

        // The song list occupies the full window height on the left; the top/bottom bars only
        // span the remaining column to its right, rather than the whole window width.
        VBox mainColumn = new VBox(topBar, centerBox, bottomBar);
        VBox.setVgrow(centerBox, Priority.ALWAYS);
        mainColumn.setMinWidth(300);

        // A SplitPane (rather than a plain HBox) lets the divider between the song list and the
        // rest of the app be dragged to resize the panel; its position is persisted via PREFS so
        // the chosen width carries over to the next run.
        SplitPane root = new SplitPane(leftBox, mainColumn);
        root.setDividerPositions(PREFS.getDouble(PREF_DIVIDER_POSITION, DEFAULT_DIVIDER_POSITION));
        root.getStyleClass().add("dark-split-pane");
        root.getDividers()
                .get(0)
                .positionProperty()
                .addListener((obs, oldValue, newValue) -> PREFS.putDouble(PREF_DIVIDER_POSITION, newValue.doubleValue()));

        double windowWidth = PREFS.getDouble(PREF_WINDOW_WIDTH, DEFAULT_WINDOW_WIDTH);
        double windowHeight = PREFS.getDouble(PREF_WINDOW_HEIGHT, DEFAULT_WINDOW_HEIGHT);
        Scene scene = new Scene(root, windowWidth, windowHeight);
        scene.getStylesheets().add(getClass().getResource("/dark-theme.css").toExternalForm());

        stage.setTitle("SoundTest");
        stage.setScene(scene);
        stage.show();

        // Persisted via PREFS so the window reopens at the same size next run.
        stage.widthProperty().addListener((obs, oldValue, newValue) -> PREFS.putDouble(PREF_WINDOW_WIDTH, newValue.doubleValue()));
        stage.heightProperty().addListener((obs, oldValue, newValue) -> PREFS.putDouble(PREF_WINDOW_HEIGHT, newValue.doubleValue()));

        stage.setOnCloseRequest(event -> {
            if (line != null) {
                line.stop();
                line.close();
                line = null;
            }
            testRunning = false;
        });
    }

    /** Runs the given actions once the notation page finishes loading (or immediately, if it
     * already has) -- several controls stay disabled until VexFlow's page script is ready to
     * receive calls. Shared so each such control doesn't need its own copy of the same
     * SUCCEEDED-state listener. */
    private static void onPageReady(WebEngine webEngine, Runnable... actions) {
        if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED) {
            for (Runnable action : actions) {
                action.run();
            }
            return;
        }
        webEngine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
            if (newState == Worker.State.SUCCEEDED) {
                for (Runnable action : actions) {
                    action.run();
                }
            }
        });
    }

    /** Returns false (leaving the UI untouched) if no microphone line could be opened. */
    private boolean startRecording(Button recordButton, Button testButton, WebEngine webEngine, Label statusLabel) {
        if (!openLine(statusLabel)) {
            return false;
        }
        // A prior Practice run may still be highlighting progress on the displayed notes; a normal
        // recording session appends fresh entries, so that highlighting no longer applies.
        callJs(webEngine, "stopTest");
        recordButton.setText("Stop");

        NoteReader reader = new NoteReader(line);
        Thread captureThread = new Thread(
                () -> runCaptureLoop(
                        reader,
                        notes -> onNotesRecorded(notes, webEngine),
                        e -> Platform.runLater(
                                () -> handleCaptureFailure(e, recordButton, testButton, statusLabel))),
                "audio-capture");
        captureThread.setDaemon(true);
        captureThread.start();
        return true;
    }

    /**
     * Compares played notes against the sequence already on the staff (from prior recording or
     * the Demo button) instead of appending new ones: each note played, in order, that matches
     * the next expected note in that sequence is highlighted on the staff to show progress.
     * Returns false (leaving the UI untouched) if no microphone line could be opened.
     */
    private boolean startTest(Button testButton, Button recordButton, WebEngine webEngine, Label statusLabel) {
        if (!openLine(statusLabel)) {
            return false;
        }
        testRunning = true;
        callJs(webEngine, "startTest");

        NoteReader reader = new NoteReader(line);
        Thread captureThread = new Thread(
                () -> runCaptureLoop(
                        reader,
                        notes -> onNotesTested(notes, webEngine),
                        e -> Platform.runLater(
                                () -> handleCaptureFailure(e, recordButton, testButton, statusLabel))),
                "audio-capture");
        captureThread.setDaemon(true);
        captureThread.start();
        return true;
    }

    /** Shared cleanup when the background capture thread dies from an unexpected exception
     * (rather than the normal line-closed path handled by stopRecording/stopTest): closes the
     * line if it's still open, resets both buttons back to their idle state, and surfaces the
     * error, so a failure doesn't just leave the UI stuck showing "Stop"/"Practicing" forever
     * with no further notes ever being captured. */
    private void handleCaptureFailure(Exception e, Button recordButton, Button testButton, Label statusLabel) {
        e.printStackTrace();
        if (line != null) {
            try {
                line.close();
            } catch (RuntimeException ignored) {
                // The line is already in a bad state from whatever caused the failure itself;
                // there's nothing more useful to do with it than drop it below.
            }
            line = null;
        }
        testRunning = false;
        recordButton.setText("Record");
        recordButton.setDisable(false);
        testButton.setText("Practice");
        testButton.setDisable(false);
        statusLabel.setText("Audio capture stopped unexpectedly:\n" + e.getMessage());
        statusLabel.setManaged(true);
        statusLabel.setVisible(true);
    }

    private void stopTest(WebEngine webEngine) {
        line.stop();
        line.close();
        line = null;
        testRunning = false;
        callJs(webEngine, "stopTest");
    }

    private boolean openLine(Label statusLabel) {
        try {
            line = AudioCapture.open();
        } catch (LineUnavailableException e) {
            statusLabel.setText("No microphone available:\n" + e.getMessage());
            statusLabel.setManaged(true);
            statusLabel.setVisible(true);
            return false;
        }
        System.out.println("Using audio format: " + line.getFormat());
        return true;
    }

    private void stopRecording(Button recordButton) {
        line.stop();
        line.close();
        line = null;
        recordButton.setText("Record");
    }

    /** Appends the DEMO_HOLES sequence as a single staff line, translated to notes via the
     * current harmonica's key, so the notation view can be exercised without a microphone. */
    private void playDemo(WebEngine webEngine) {
        playHoles(List.of(new SongLine(Arrays.stream(DEMO_HOLES).boxed().toList(), List.of())), webEngine);
    }

    /**
     * Opens a file chooser for a song file listing harmonica hole numbers (e.g. "4 -4 5 6 5 -4
     * 4"), one staff line per text line, and replaces the current staff entries with that
     * sequence translated to notes via the current harmonica's key.
     */
    private void importSong(Stage stage, WebEngine webEngine, Label statusLabel) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Import Song");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Text files", "*.txt"));
        if (importFolder != null) {
            File initialDirectory = new File(importFolder);
            if (initialDirectory.isDirectory()) {
                chooser.setInitialDirectory(initialDirectory);
            }
        }
        File file = chooser.showOpenDialog(stage);
        if (file == null) {
            return;
        }
        loadSongFile(file, webEngine, statusLabel);
    }

    /** Parses a song file (see {@link SongParser} for the format) and replaces the current staff
     * entries with that sequence translated to notes via the current harmonica's key. Shared by
     * the Import file chooser and the left-hand song list. */
    private void loadSongFile(File file, WebEngine webEngine, Label statusLabel) {
        List<SongLine> lines;
        try {
            lines = SongParser.parse(Files.readString(file.toPath()));
        } catch (IOException e) {
            statusLabel.setText("Could not read song file:\n" + e.getMessage());
            statusLabel.setManaged(true);
            statusLabel.setVisible(true);
            return;
        }

        callJs(webEngine, "clearEntries");
        playHoles(lines, webEngine);
    }

    /** Opens the given song file in the system's default text editor (or file-open handler, if
     * no editor is registered for .txt), so lyrics/hole numbers can be tweaked outside the app.
     * Runs the Desktop call on a background thread: on some platforms/configurations it blocks
     * synchronously (e.g. waiting on a native launcher call), and doing that on the FX
     * Application Thread would freeze the whole UI until it returns. */
    private void editSongFile(File file, Label statusLabel) {
        if (file == null) {
            return;
        }
        if (!Desktop.isDesktopSupported()) {
            showEditError(statusLabel, "No text editor available on this system.");
            return;
        }
        Thread editThread = new Thread(
                () -> {
                    try {
                        Desktop desktop = Desktop.getDesktop();
                        if (desktop.isSupported(Desktop.Action.EDIT)) {
                            desktop.edit(file);
                        } else if (desktop.isSupported(Desktop.Action.OPEN)) {
                            desktop.open(file);
                        } else {
                            Platform.runLater(
                                    () -> showEditError(statusLabel, "No text editor available on this system."));
                        }
                    } catch (IOException | UnsupportedOperationException e) {
                        Platform.runLater(
                                () -> showEditError(statusLabel, "Could not open song file:\n" + e.getMessage()));
                    }
                },
                "song-editor-launch");
        editThread.setDaemon(true);
        editThread.start();
    }

    private void showEditError(Label statusLabel, String message) {
        statusLabel.setText(message);
        statusLabel.setManaged(true);
        statusLabel.setVisible(true);
    }

    /** Repopulates the left-hand song list with the .txt files in the current import folder
     * (sorted by name), or leaves it empty (showing its placeholder) if no folder is set. */
    private void refreshSongList(ListView<File> songListView) {
        songListView.getItems().clear();
        if (importFolder == null) {
            return;
        }
        File dir = new File(importFolder);
        if (!dir.isDirectory()) {
            return;
        }
        File[] files = dir.listFiles((d, name) -> new File(d, name).isFile() && name.toLowerCase().endsWith(".txt"));
        if (files == null) {
            return;
        }
        Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        songListView.getItems().addAll(files);
    }

    /** Appends each hole number as a staff entry, translated to a note via the current
     * harmonica's key; hole numbers with no match on the current harmonica are skipped. Each
     * SongLine is rendered as its own staff line, matching the input song's line breaks, and any
     * lyric word aligned to a hole is carried along so it renders under that note.
     *
     * <p>All entries are sent to JS in a single {@code appendEntries} call rather than one
     * {@code appendEntry} call per note: each call re-renders the whole staff from scratch, so
     * appending notes one at a time made loading a long song visibly slow (quadratic in the
     * number of notes). The live microphone/test paths still append one note at a time via
     * {@code appendEntry} since those need to render as each note is detected. */
    private void playHoles(List<SongLine> lines, WebEngine webEngine) {
        Harmonica currentHarmonica = harmonica;
        StringBuilder json = new StringBuilder("[");
        boolean first = true;
        for (SongLine line : lines) {
            List<Integer> holes = line.holes();
            List<String> words = line.words();
            for (int i = 0; i < holes.size(); i++) {
                HarmonicaHole hole = currentHarmonica.byNumber(holes.get(i));
                if (hole == null) {
                    continue;
                }
                boolean endLine = i == holes.size() - 1;
                String word = i < words.size() ? words.get(i) : "";
                if (!first) {
                    json.append(',');
                }
                first = false;
                json.append("{\"keys\":[\"")
                        .append(jsonEscape(NoteUtils.toVexFlowKey(hole.noteName())))
                        .append("\"],\"letters\":\"")
                        .append(jsonEscape(hole.noteName()))
                        .append("\",\"holes\":\"")
                        .append(jsonEscape(hole.holeString()))
                        .append("\",\"lyric\":\"")
                        .append(jsonEscape(word))
                        .append("\",\"endLine\":")
                        .append(endLine)
                        .append('}');
            }
        }
        json.append(']');
        callJs(webEngine, "appendEntries", json.toString());
    }

    /** Escapes a string for embedding as a JSON string literal (used to build the batch payload
     * for {@code appendEntries}; hole strings in particular can contain a literal quote, e.g.
     * {@code 4"} for draw notation). */
    private static String jsonEscape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                default -> {
                    if (c < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) c));
                    } else {
                        escaped.append(c);
                    }
                }
            }
        }
        return escaped.toString();
    }

    private void openSettingsPopup(Node anchor, WebEngine webEngine, Runnable onFolderChanged) {
        Label keyLabel = new Label("Key:");
        keyLabel.setStyle("-fx-text-fill: #e8e8e8;");
        ComboBox<HarmonicaKey> keyCombo = new ComboBox<>(FXCollections.observableArrayList(HarmonicaKey.values()));
        keyCombo.setValue(harmonica.key());
        keyCombo.setStyle(CONTROL_STYLE);
        keyCombo.setOnAction(event -> {
            harmonica = new Harmonica(keyCombo.getValue());
            PREFS.put(PREF_KEY, keyCombo.getValue().name());
        });
        HBox keyRow = new HBox(10, keyLabel, keyCombo);
        keyRow.setAlignment(Pos.CENTER_LEFT);

        Label spacingLabel = new Label("Spacing:");
        spacingLabel.setStyle("-fx-text-fill: #e8e8e8;");
        Slider spacingSlider = new Slider(40, 160, noteSpacing);
        spacingSlider.setPrefWidth(120);
        Label spacingValueLabel = new Label(String.valueOf(noteSpacing));
        spacingValueLabel.setStyle("-fx-text-fill: #e8e8e8;");
        spacingValueLabel.setPrefWidth(28);
        spacingSlider.valueProperty().addListener((obs, oldValue, newValue) -> {
            noteSpacing = newValue.intValue();
            spacingValueLabel.setText(String.valueOf(noteSpacing));
            callJs(webEngine, "setSpacing", noteSpacing);
            PREFS.putInt(PREF_SPACING, noteSpacing);
        });
        HBox spacingRow = new HBox(10, spacingLabel, spacingSlider, spacingValueLabel);
        spacingRow.setAlignment(Pos.CENTER_LEFT);

        Label noteSizeLabel = new Label("Note size:");
        noteSizeLabel.setStyle("-fx-text-fill: #e8e8e8;");
        Slider noteSizeSlider = new Slider(0.5, 2.0, noteScale);
        noteSizeSlider.setPrefWidth(120);
        Label noteSizeValueLabel = new Label(String.format("%.1fx", noteScale));
        noteSizeValueLabel.setStyle("-fx-text-fill: #e8e8e8;");
        noteSizeValueLabel.setPrefWidth(32);
        noteSizeSlider.valueProperty().addListener((obs, oldValue, newValue) -> {
            noteScale = newValue.doubleValue();
            noteSizeValueLabel.setText(String.format("%.1fx", noteScale));
            callJs(webEngine, "setNoteSize", noteScale);
            PREFS.putDouble(PREF_NOTE_SCALE, noteScale);
        });
        HBox noteSizeRow = new HBox(10, noteSizeLabel, noteSizeSlider, noteSizeValueLabel);
        noteSizeRow.setAlignment(Pos.CENTER_LEFT);

        Label annotationSizeLabel = new Label("Holes/Notes size:");
        annotationSizeLabel.setStyle("-fx-text-fill: #e8e8e8;");
        Slider annotationSizeSlider = new Slider(8, 24, annotationSize);
        annotationSizeSlider.setPrefWidth(120);
        Label annotationSizeValueLabel = new Label(String.valueOf(annotationSize));
        annotationSizeValueLabel.setStyle("-fx-text-fill: #e8e8e8;");
        annotationSizeValueLabel.setPrefWidth(28);
        annotationSizeSlider.valueProperty().addListener((obs, oldValue, newValue) -> {
            annotationSize = newValue.intValue();
            annotationSizeValueLabel.setText(String.valueOf(annotationSize));
            callJs(webEngine, "setAnnotationSize", annotationSize);
            PREFS.putInt(PREF_ANNOTATION_SIZE, annotationSize);
        });
        HBox annotationSizeRow = new HBox(10, annotationSizeLabel, annotationSizeSlider, annotationSizeValueLabel);
        annotationSizeRow.setAlignment(Pos.CENTER_LEFT);

        Label importFolderLabel = new Label("Import folder:");
        importFolderLabel.setStyle("-fx-text-fill: #e8e8e8;");
        Label importFolderValueLabel = new Label(importFolder == null ? "(default)" : importFolder);
        importFolderValueLabel.setStyle("-fx-text-fill: #e8e8e8;");
        importFolderValueLabel.setPrefWidth(120);
        importFolderValueLabel.setMaxWidth(120);
        Button browseButton = new Button("Browse…");
        browseButton.setStyle(CONTROL_STYLE);
        browseButton.setOnAction(event -> {
            DirectoryChooser dirChooser = new DirectoryChooser();
            dirChooser.setTitle("Default Import Folder");
            if (importFolder != null) {
                File initialDirectory = new File(importFolder);
                if (initialDirectory.isDirectory()) {
                    dirChooser.setInitialDirectory(initialDirectory);
                }
            }
            File chosen = dirChooser.showDialog(anchor.getScene().getWindow());
            if (chosen != null) {
                importFolder = chosen.getAbsolutePath();
                importFolderValueLabel.setText(importFolder);
                PREFS.put(PREF_IMPORT_FOLDER, importFolder);
                onFolderChanged.run();
            }
        });
        HBox importFolderRow = new HBox(10, importFolderLabel, importFolderValueLabel, browseButton);
        importFolderRow.setAlignment(Pos.CENTER_LEFT);

        // Resets every option above to its out-of-the-box value; the slider listeners already
        // handle updating their own label, pushing to JS, and persisting to PREFS, so this only
        // needs to drive their values plus the two controls that aren't sliders.
        Button defaultButton = new Button("Default");
        defaultButton.setStyle(CONTROL_STYLE);
        defaultButton.setOnAction(event -> {
            keyCombo.setValue(DEFAULT_HARMONICA_KEY);
            harmonica = new Harmonica(DEFAULT_HARMONICA_KEY);
            PREFS.put(PREF_KEY, DEFAULT_HARMONICA_KEY.name());

            spacingSlider.setValue(DEFAULT_SPACING);
            noteSizeSlider.setValue(DEFAULT_NOTE_SCALE);
            annotationSizeSlider.setValue(DEFAULT_ANNOTATION_SIZE);

            importFolder = null;
            importFolderValueLabel.setText("(default)");
            PREFS.remove(PREF_IMPORT_FOLDER);
            onFolderChanged.run();
        });
        HBox defaultRow = new HBox(defaultButton);
        defaultRow.setAlignment(Pos.CENTER_RIGHT);

        VBox content = new VBox(
                10, keyRow, spacingRow, noteSizeRow, annotationSizeRow, importFolderRow, defaultRow);
        content.setPadding(new Insets(12));
        content.setStyle(
                "-fx-background-color: #2e2e2e;"
                        + "-fx-background-radius: 6;"
                        + "-fx-border-color: #4a4a4a;"
                        + "-fx-border-radius: 6;");
        content.getStylesheets().add(getClass().getResource("/dark-theme.css").toExternalForm());

        // A Popup (rather than a Stage) has no title bar or decorations, so it can't be dragged,
        // and setAutoHide makes it disappear as soon as a click lands outside it.
        Popup popup = new Popup();
        popup.setAutoHide(true);
        popup.getContent().add(content);

        // Right-align the popup with the anchor button (it sits in the top-right corner), using
        // the content's preferred width since the popup itself has no layout bounds yet.
        Bounds anchorBounds = anchor.localToScreen(anchor.getBoundsInLocal());
        double x = anchorBounds.getMaxX() - content.prefWidth(-1);
        double y = anchorBounds.getMaxY() + 4;
        popup.show(anchor, x, y);
    }

    /**
     * Invokes onCommittedNotes each time the sounding note(s) change to a new, non-silent
     * combination — so a held note fires once, not once per hop.
     *
     * <p>A raw per-hop FFT peak can be a one-off spectral blip (a stray overtone or noise bin
     * that briefly clears the magnitude threshold) rather than a real sounding note, so a note is
     * only trusted once it appears in two consecutive hops. This is a per-note check (via name
     * membership), not a whole-chord signature match, so one note settling a hop later than
     * another doesn't suppress either of them.
     *
     * <p>Any exception from reader.readNext() (which also runs the FFT/peak-picking logic) is
     * reported to onError instead of propagating, since an uncaught exception here would
     * otherwise just silently kill this daemon thread with no UI feedback -- the Record/Practice
     * button would be left showing "Stop"/"Practicing" with no further notes ever captured.
     */
    private void runCaptureLoop(
            NoteReader reader, Consumer<List<DetectedNote>> onCommittedNotes, Consumer<Exception> onError) {
        String committedSignature = "";
        List<DetectedNote> previousRaw = List.of();

        while (true) {
            List<DetectedNote> rawNotes;
            try {
                rawNotes = reader.readNext();
            } catch (Exception e) {
                onError.accept(e);
                return;
            }
            if (rawNotes == null) {
                return;
            }

            Set<String> previousNames = previousRaw.stream().map(DetectedNote::name).collect(Collectors.toSet());
            List<DetectedNote> notes = rawNotes.stream().filter(n -> previousNames.contains(n.name())).toList();
            previousRaw = rawNotes;

            List<String> names = notes.stream().map(DetectedNote::name).toList();
            String signature = String.join("+", names);

            if (!signature.equals(committedSignature)) {
                committedSignature = signature;
                if (!signature.isEmpty()) {
                    onCommittedNotes.accept(notes);
                }
            }
        }
    }

    private void onNotesRecorded(List<DetectedNote> notes, WebEngine webEngine) {
        Harmonica currentHarmonica = harmonica;
        List<String> names = notes.stream().map(DetectedNote::name).toList();
        String keysJson = notes.stream()
                .map(note -> "\"" + jsonEscape(NoteUtils.toVexFlowKey(note.name())) + "\"")
                .collect(Collectors.joining(",", "[", "]"));
        String letters = String.join("+", names);
        String holes = notes.stream()
                .map(note -> {
                    HarmonicaHole hole = currentHarmonica.closestHole(note.frequencyHz());
                    return hole != null ? hole.holeString() : NO_HOLE_LABEL;
                })
                .collect(Collectors.joining("+"));
        Platform.runLater(() -> callJs(webEngine, "appendEntry", keysJson, letters, holes));
    }

    private void onNotesTested(List<DetectedNote> notes, WebEngine webEngine) {
        String letters = notes.stream().map(DetectedNote::name).collect(Collectors.joining("+"));
        Platform.runLater(() -> callJs(webEngine, "testNote", letters));
    }

    private static void callJs(WebEngine webEngine, String function, Object... args) {
        try {
            JSObject window = (JSObject) webEngine.executeScript("window");
            window.call(function, args);
        } catch (RuntimeException e) {
            // The WebEngine can already be torn down by the time this runs (e.g. a capture-thread
            // callback that was in flight via Platform.runLater when the window was closed); there
            // is nothing useful to recover, so just drop the call instead of crashing the caller.
            System.err.println("Ignoring JS call '" + function + "' after WebEngine became unavailable: " + e);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
