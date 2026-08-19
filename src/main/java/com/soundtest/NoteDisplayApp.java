package com.soundtest;

import java.util.List;
import java.util.Set;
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
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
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

    // Read by the capture thread, written only from the Key ComboBox listener on the FX thread.
    private volatile Harmonica harmonica = new Harmonica(HarmonicaKey.C);

    // Horizontal pixel width per staff note; only touched from the FX thread (spacing slider
    // listener). Must match notation.html's initial STAVE_WIDTH.
    private int noteSpacing = 80;

    // Only touched from the FX thread (button handler and window-close handler).
    private TargetDataLine line;

    @Override
    public void start(Stage stage) {
        WebView notationView = new WebView();
        notationView.setContextMenuEnabled(false);
        WebEngine webEngine = notationView.getEngine();
        webEngine.load(getClass().getResource("/notation.html").toExternalForm());

        Label statusLabel = new Label();
        statusLabel.setWrapText(true);
        statusLabel.setStyle("-fx-text-fill: #ff6b6b; -fx-font-size: 14px;");
        statusLabel.setPadding(new Insets(10, 10, 0, 10));
        statusLabel.setManaged(false);
        statusLabel.setVisible(false);

        // Music notation is always shown; these toggles only control the extra hole-number and
        // letter-name annotations layered on top of each note.
        ToggleButton holesToggle = new ToggleButton("Holes");
        holesToggle.setSelected(true);
        holesToggle.setStyle(TOGGLE_SELECTED_STYLE);
        holesToggle.selectedProperty().addListener((obs, oldValue, selected) -> {
            holesToggle.setStyle(selected ? TOGGLE_SELECTED_STYLE : CONTROL_STYLE);
            callJs(webEngine, "setShowHoles", selected);
        });

        ToggleButton lettersToggle = new ToggleButton("Notes");
        lettersToggle.setSelected(true);
        lettersToggle.setStyle(TOGGLE_SELECTED_STYLE);
        lettersToggle.selectedProperty().addListener((obs, oldValue, selected) -> {
            lettersToggle.setStyle(selected ? TOGGLE_SELECTED_STYLE : CONTROL_STYLE);
            callJs(webEngine, "setShowLetters", selected);
        });

        Button settingsButton = new Button("⚙");
        settingsButton.setStyle(CONTROL_STYLE + "-fx-font-size: 16px;");
        settingsButton.setOnAction(event -> openSettingsPopup(settingsButton, webEngine));

        HBox topBar = new HBox(10, holesToggle, lettersToggle, settingsButton);
        topBar.setAlignment(Pos.CENTER_RIGHT);
        topBar.setPadding(new Insets(10));
        topBar.setStyle("-fx-background-color: #1e1e1e;");

        Button recordButton = new Button("Start");
        recordButton.setStyle(CONTROL_STYLE);
        // Disabled until the notation page finishes loading, so a click can't race appendEntry
        // calls against VexFlow's page script not being parsed yet.
        recordButton.setDisable(true);
        webEngine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
            if (newState == Worker.State.SUCCEEDED) {
                recordButton.setDisable(false);
            }
        });
        recordButton.setOnAction(event -> {
            if (line == null) {
                startRecording(recordButton, webEngine, statusLabel);
            } else {
                stopRecording(recordButton);
            }
        });

        Button clearButton = new Button("Clear");
        clearButton.setStyle(CONTROL_STYLE);
        clearButton.setOnAction(event -> {
            callJs(webEngine, "clearEntries");
            statusLabel.setText("");
            statusLabel.setManaged(false);
            statusLabel.setVisible(false);
        });

        HBox bottomBar = new HBox(10, recordButton, clearButton);
        bottomBar.setAlignment(Pos.BOTTOM_RIGHT);
        bottomBar.setPadding(new Insets(10));
        bottomBar.setStyle("-fx-background-color: #1e1e1e;");

        VBox centerBox = new VBox(statusLabel, notationView);
        VBox.setVgrow(notationView, Priority.ALWAYS);

        BorderPane root = new BorderPane();
        root.setTop(topBar);
        root.setCenter(centerBox);
        root.setBottom(bottomBar);
        root.setStyle("-fx-background-color: #1e1e1e;");

        Scene scene = new Scene(root, 640, 440);
        scene.getStylesheets().add(getClass().getResource("/dark-theme.css").toExternalForm());

        stage.setTitle("SoundTest");
        stage.setScene(scene);
        stage.show();

        stage.setOnCloseRequest(event -> {
            if (line != null) {
                line.stop();
                line.close();
            }
        });
    }

    private void startRecording(Button recordButton, WebEngine webEngine, Label statusLabel) {
        try {
            line = AudioCapture.open();
        } catch (LineUnavailableException e) {
            statusLabel.setText("No microphone available:\n" + e.getMessage());
            statusLabel.setManaged(true);
            statusLabel.setVisible(true);
            return;
        }
        System.out.println("Using audio format: " + line.getFormat());
        recordButton.setText("Stop");

        NoteReader reader = new NoteReader(line);
        Thread captureThread = new Thread(() -> runCaptureLoop(reader, webEngine), "audio-capture");
        captureThread.setDaemon(true);
        captureThread.start();
    }

    private void stopRecording(Button recordButton) {
        line.stop();
        line.close();
        line = null;
        recordButton.setText("Start");
    }

    private void openSettingsPopup(Node anchor, WebEngine webEngine) {
        Label keyLabel = new Label("Key:");
        keyLabel.setStyle("-fx-text-fill: #e8e8e8;");
        ComboBox<HarmonicaKey> keyCombo = new ComboBox<>(FXCollections.observableArrayList(HarmonicaKey.values()));
        keyCombo.setValue(harmonica.key());
        keyCombo.setStyle(CONTROL_STYLE);
        keyCombo.setOnAction(event -> harmonica = new Harmonica(keyCombo.getValue()));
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
        });
        HBox spacingRow = new HBox(10, spacingLabel, spacingSlider, spacingValueLabel);
        spacingRow.setAlignment(Pos.CENTER_LEFT);

        VBox content = new VBox(10, keyRow, spacingRow);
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
     * Renders one staff entry each time the sounding note(s) change to a new, non-silent
     * combination — so a held note produces a single entry, not one per hop.
     *
     * <p>A raw per-hop FFT peak can be a one-off spectral blip (a stray overtone or noise bin
     * that briefly clears the magnitude threshold) rather than a real sounding note, so a note is
     * only trusted once it appears in two consecutive hops. This is a per-note check (via name
     * membership), not a whole-chord signature match, so one note settling a hop later than
     * another doesn't suppress either of them.
     */
    private void runCaptureLoop(NoteReader reader, WebEngine webEngine) {
        String committedSignature = "";
        List<DetectedNote> previousRaw = List.of();

        while (true) {
            List<DetectedNote> rawNotes = reader.readNext();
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
                    Harmonica currentHarmonica = harmonica;
                    String keysJson = notes.stream()
                            .map(note -> "\"" + NoteUtils.toVexFlowKey(note.name()) + "\"")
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
            }
        }
    }

    private static void callJs(WebEngine webEngine, String function, Object... args) {
        JSObject window = (JSObject) webEngine.executeScript("window");
        window.call(function, args);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
