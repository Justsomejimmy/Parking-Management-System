package lib;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import lib.model.Section;
import lib.model.Sensor;
import lib.status.GarageStatus;
import lib.status.SensorStatus;
import lib.config.Configuration;
import java.io.OutputStream;
import java.io.PrintStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

public class GarageGUI extends Application implements Observer {
    private Garage garage;
    private List<Section> sectionList;
    private int currentSectionIndex = 0;
    private String lastRenderedSectionId = null;
    private Sensor focusedSensor = null;
    private GridPane grid;
    private VBox rightSidebar;
    private VBox leftSidebar;
    private VBox actionLogBox;
    private ScrollPane logScrollPane;
    private Map<String, VBox> sensorNodes = new HashMap<>();
    private Map<String, Button> sectionButtons = new HashMap<>();

    private static Garage staticGarage;

    private Text headerText;
    private Text totalAvailableText;
    private TextFlow sensorResult;

    private ScheduledExecutorService executor;

    private Button emergencyButton;
    private boolean emergencyActive = false;

    private DateTimeFormatter formatter =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(java.time.ZoneId.systemDefault());

    private final PrintStream originalOut = System.out;
    private final PrintStream originalErr = System.err;

    public static void setGarage(Garage g) {
        staticGarage = g;
    }

    /**
     * Entry point for the JavaFX application.
     * Initializes the Garage from configuration, builds the layout,
     * and renders the first Section.
     *
     * @param stage The primary window for this JavaFX application
     */
    @Override
    public void start(Stage stage) {
        if (staticGarage != null) {
            garage = staticGarage;
        } else {
            garage = Configuration.parse(
                new String[]{"src/main/java/lib/config/DefaultGarage.JSON"}
            );
        }

        if (garage == null) {
            System.out.println("Failed to load garage configuration.");
            return;
        }

        garage.addObserver(this);
        if (staticGarage == null) {
            this.garage.initRun();
            new Thread(garage).start();
        }

        sectionList = new ArrayList<>(garage.getSections().values());

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #D3D3D3;");

        createHeader(root);
        createCenterGrid(root);
        createRightSidebar(root);
        createLeftSidebar(root);
        createActionLog(root);
        redirectSystemOutToLog();

        // Initial render creates the nodes
        refreshUI();
        startAutoRefresh();

        Scene scene = new Scene(root, 1300, 800);
        stage.setTitle("Garage Monitoring Dashboard");
        stage.setScene(scene);
        stage.show();
    }

    private void createHeader(BorderPane root) {
        headerText = new Text();
        headerText.setStyle("-fx-font-size: 26px; -fx-font-weight: bold;");

        headerText.setFill(Color.WHITE);

        HBox header = new HBox(headerText);
        header.setAlignment(Pos.CENTER);
        header.setPadding(new Insets(20));
        header.setStyle("-fx-background-color: #263238; -fx-font-family: 'Consolas';");

        root.setTop(header);
    }

    private void createCenterGrid(BorderPane root) {
        grid = new GridPane();
        grid.setHgap(15);
        grid.setVgap(15);
        grid.setPadding(new Insets(30));
        grid.setAlignment(Pos.CENTER);

        Button left = new Button("<");
        Button right = new Button(">");

        left.setOnAction(e -> {
            if (currentSectionIndex > 0) {
                currentSectionIndex--;
                refreshUI();
            }
        });

        right.setOnAction(e -> {
            if (currentSectionIndex < sectionList.size() - 1) {
                currentSectionIndex++;
                refreshUI();
            }
        });

        HBox navButtons = new HBox(15, left, right);
        navButtons.setAlignment(Pos.CENTER);

        VBox centerWrapper = new VBox();
        centerWrapper.setStyle("-fx-background-color: #CFD8DC; -fx-padding: 20;");
        centerWrapper.getChildren().addAll(grid, navButtons);

        root.setCenter(centerWrapper);
    }

    private void createRightSidebar(BorderPane root) {
        rightSidebar = new VBox(15);
        rightSidebar.setPadding(new Insets(20));
        rightSidebar.setPrefWidth(250);
        rightSidebar.setStyle("-fx-background-color: #B0BEC5;");

        Text title = new Text("Sections Overview");
        title.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-font-family: 'Consolas';");
        rightSidebar.getChildren().add(title);

        for (Section sec : sectionList) {
            Button secButton = new Button();
            secButton.setMaxWidth(Double.MAX_VALUE);
            secButton.setOnAction(e -> {
                currentSectionIndex = sectionList.indexOf(sec);
                refreshUI();
            });
            sectionButtons.put(sec.getSectionId(), secButton);
            rightSidebar.getChildren().add(secButton);
        }

        rightSidebar.getChildren().add(new Separator());

        totalAvailableText = new Text();
        totalAvailableText.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;");
        rightSidebar.getChildren().add(totalAvailableText);

        root.setRight(rightSidebar);
    }

    private void createLeftSidebar(BorderPane root) {
        leftSidebar = new VBox(20);
        leftSidebar.setPadding(new Insets(20));
        leftSidebar.setPrefWidth(250);
        leftSidebar.setStyle("-fx-background-color: #B0BEC5; -fx-padding: 15;");

        emergencyButton = new Button("Activate Emergency Mode");
        emergencyButton.setMaxWidth(Double.MAX_VALUE);
        emergencyButton.setStyle("-fx-background-color: red; -fx-text-fill: white; -fx-font-weight: bold; -fx-font-family: 'Consolas';");

        emergencyButton.setOnAction(e -> {
            toggleEmergency();
            refreshUI();
        });

        Label adminTitle = new Label("Admin Panel");
        adminTitle.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-font-family: 'Consolas';");

        TextField sensorInput = new TextField();
        sensorInput.setPromptText("Enter Sensor ID");

        sensorResult = new TextFlow();
        sensorResult.setLineSpacing(5);

        Button lookupBtn = new Button("Lookup Sensor");
        lookupBtn.setStyle("-fx-font-family: 'Consolas';");
        lookupBtn.setMaxWidth(Double.MAX_VALUE);

        lookupBtn.setOnAction(e -> {

            String input = sensorInput.getText().trim().toUpperCase();
            String sectionId = this.sectionList.get(currentSectionIndex).getSectionId();
            String fullLookup = sectionId + "||" + input;
            Sensor sensor = garage.getSensor(fullLookup);
            this.focusedSensor = sensor;
            if (sensor == null) {
                sensorResult.getChildren().clear();
                Text error = new Text("Sensor Not Found");
                error.setStyle("-fx-fill: red; -fx-font-weight: bold;");
                sensorResult.getChildren().add(error);
                return;
            }
            refreshUI();
        });

        leftSidebar.getChildren().addAll(
                emergencyButton,
                new Separator(),
                adminTitle,
                sensorInput,
                lookupBtn,
                sensorResult
        );

        root.setLeft(leftSidebar);
    }

    private void updateLeftSideBar () {
        Object leftSidebarChild = leftSidebar.getChildren().get(5);
        if (leftSidebarChild instanceof TextField) {
            TextField sensorResult = (TextField) leftSidebarChild;
            String input = sensorResult.getText().trim().toUpperCase();
            String sectionId = this.sectionList.get(currentSectionIndex).getSectionId();
            String fullLookup = sectionId + "||" + input;
            Sensor sensor = garage.getSensor(fullLookup);
            this.focusedSensor = sensor;
            refreshUI();
        }
    }

    private void createActionLog(BorderPane root) {
        actionLogBox = new VBox(2);
        actionLogBox.setPadding(new Insets(5));

        Label actionLogLabel = new Label("ACTION LOG");
        actionLogLabel.setStyle("-fx-background-color: #263238; -fx-text-fill: white; -fx-padding: 2 5 2 5; -fx-font-weight: bold;");

        HBox logHeader = new HBox(10, actionLogLabel);
        logHeader.setAlignment(Pos.CENTER_LEFT);
        logHeader.setPadding(new Insets(5, 10, 5, 10));
        logHeader.setStyle("-fx-background-color: #E0E0E0;");

        logScrollPane = new ScrollPane(actionLogBox);
        logScrollPane.setPrefHeight(200);
        logScrollPane.setFitToWidth(true);

        VBox container = new VBox(0, logHeader, logScrollPane);
        container.setStyle("-fx-border-color: #263238; -fx-border-width: 1;");
        root.setBottom(container);
    }

    /**
     * Renders the currently selected Section onto the GridPane.
     * Reuses existing nodes where possible to improve performance and reduce memory usage.
     */
    private void renderSection() {
        Section section = sectionList.get(currentSectionIndex);
        headerText.setText(garage.getGarageId() + " - " + section.getSectionId());

        boolean sectionChanged = !section.getSectionId().equals(lastRenderedSectionId);
        if (sectionChanged) {
            grid.getChildren().clear();
            lastRenderedSectionId = section.getSectionId();
        }

        int row = 0, col = 0;
        int spotsPerRow = (int)Math.ceil(Math.sqrt(section.getSensors().size()));
        Color handicapBlue = Color.web("#87CEFA");

        for (Sensor sensor : section.getSensors().values()) {
            sensor.check();
            String sensorFullId = sensor.getFullId();

            VBox spot = sensorNodes.get(sensorFullId);
            Rectangle rect;
            Label label;
            Circle checkInLight;

            if (spot == null) {
                rect = new Rectangle(60, 60);
                rect.setArcHeight(8);
                rect.setArcWidth(8);
                rect.setStroke(Color.DARKGRAY);

                label = new Label(sensor.getSensorId());
                label.setStyle("-fx-font-weight: bold; -fx-font-size: 14px;");

                checkInLight = new Circle(5);
                checkInLight.setStroke(Color.GRAY);
                checkInLight.setFill(Color.TRANSPARENT);

                HBox labelBox = new HBox(5, label, checkInLight);
                labelBox.setAlignment(Pos.CENTER);

                spot = new VBox(5, rect, labelBox);
                spot.setAlignment(Pos.CENTER);
                spot.setStyle("-fx-background-color: white; -fx-padding: 5; -fx-border-color: #B0BEC5; -fx-border-width: 1; -fx-border-radius: 5; -fx-cursor: hand;");
                spot.setPadding(new Insets(5));

                final Sensor currentSensor = sensor;
                final VBox clickableSpot = spot;

                clickableSpot.setOnMouseClicked(event -> {
                    this.focusedSensor = currentSensor;
                    refreshUI();
                });

                clickableSpot.setOnMouseEntered(e ->
                        clickableSpot.setStyle("-fx-background-color: #E3F2FD; -fx-padding: 5; -fx-border-color: #1565C0; -fx-border-width: 2; -fx-border-radius: 5;")
                );

                clickableSpot.setOnMouseExited(e ->
                        clickableSpot.setStyle("-fx-background-color: white; -fx-padding: 5; -fx-border-color: #B0BEC5; -fx-border-width: 1; -fx-border-radius: 5;")
                );

                sensorNodes.put(sensorFullId, clickableSpot);
            } else {
                rect = (Rectangle) spot.getChildren().get(0);
                HBox labelBox = (HBox) spot.getChildren().get(1);
                label = (Label) labelBox.getChildren().get(0);
                checkInLight = (Circle) labelBox.getChildren().get(1);
            }

            // Update status-based visuals
            if (sensor.getStatus() == SensorStatus.OCCUPIED) {
                rect.setFill(sensor.isHandicapped() ? Color.PURPLE : Color.RED);
            } else if (sensor.getStatus() == SensorStatus.OVERSTAY) {
                rect.setFill(Color.ORANGE);
            } else if (sensor.getStatus() == SensorStatus.EMERGENCY) {
                rect.setFill(Color.BLACK);
            } else {
                rect.setFill(sensor.isHandicapped() ? handicapBlue : Color.GREEN);
            }

            // Update check-in light
            java.time.Instant now = java.time.Instant.now();
            if (java.time.Duration.between(sensor.getLastUpdate(), now).toSeconds() < 1) {
                checkInLight.setFill(Color.YELLOW);
            } else {
                checkInLight.setFill(Color.TRANSPARENT);
            }

            if (sectionChanged) {
                grid.add(spot, col, row);
            }

            col++;
            if (col == spotsPerRow) {
                col = 0;
                row++;
                if (row % 2 == 0) row += 1;
            }
        }

        updateRightSidebar();
    }

    private void displaySensorInfo(Sensor sensor) {
        if (sensor == null) {
            return;
        }
        sensorResult.getChildren().clear();

        Text fullIdLabel = new Text("Full ID: ");
        fullIdLabel.setStyle("-fx-font-weight: bold;");
        Text fullIdValue = new Text(sensor.getFullId() + "\n");

        Text statusLabel = new Text("Status: ");
        statusLabel.setStyle("-fx-font-weight: bold;");
        Text statusValue = new Text(sensor.getStatus() + "\n");

        Text handicapLabel = new Text("Handicapped: ");
        handicapLabel.setStyle("-fx-font-weight: bold;");
        Text handicapValue = new Text(sensor.isHandicapped() ? "Yes\n" : "No\n");

        Text lastUpdateLabel = new Text("Last Update: ");
        lastUpdateLabel.setStyle("-fx-font-weight: bold;");
        Text lastUpdateValue = new Text(formatter.format(sensor.getLastUpdate()));

        sensorResult.getChildren().addAll(
                fullIdLabel, fullIdValue,
                statusLabel, statusValue,
                handicapLabel, handicapValue,
                lastUpdateLabel, lastUpdateValue
        );

        sensorResult.setStyle(
                "-fx-font-family: 'Consolas';" +
                        "-fx-font-size: 14px;" +
                        "-fx-fill: #263238;"
        );
    }

    private void updateRightSidebar() {
        for (Section sec : sectionList) {
            Button secButton = sectionButtons.get(sec.getSectionId());
            if (secButton != null) {
                secButton.setText(sec.getSectionId() + " : " + sec.getAvailableSensors() + "/" + sec.getTotalSensors());
                secButton.setStyle(
                        "-fx-font-family: 'Consolas';" +
                                "-fx-font-size: 14px;" +
                                "-fx-fill: #263238;"
                );
            }
        }

        if (totalAvailableText != null) {
            totalAvailableText.setText("Total Available: " + this.garage.getAvailableSensors() + " / " + this.garage.getTotalSensors());
            totalAvailableText.setStyle(
                    "-fx-font-family: 'Consolas';" +
                            "-fx-font-size: 14px;" +
                            "-fx-fill: #263238;"
            );
        }
    }

    private void toggleEmergency() {
        if (!emergencyActive) {
            garage.processSignal(
                    new GarageSignal.EmergencySignal(GarageSignal.SignalType.ENTER_EMERGENCY_MODE, garage.getGarageId())
            );

            emergencyButton.setText("Deactivate Emergency Mode");
            emergencyButton.setStyle("-fx-background-color: black; -fx-text-fill: white; -fx-font-weight: bold; -fx-font-family: 'Consolas';");
            emergencyActive = true;

            System.out.println("Emergency mode activated.");
        } else {
            garage.processSignal(
                    new GarageSignal.EmergencySignal(GarageSignal.SignalType.EXIT_EMERGENCY_MODE, garage.getGarageId())
            );

            emergencyButton.setText("Activate Emergency Mode");
            emergencyButton.setStyle("-fx-background-color: red; -fx-text-fill: white;");
            emergencyActive = false;

            System.out.println("Emergency mode deactivated.");
        }
    }

    private void startAutoRefresh() {
        executor = Executors.newSingleThreadScheduledExecutor();
        executor.scheduleAtFixedRate(() ->
                        Platform.runLater(this::refreshUI),
                1, 1, TimeUnit.SECONDS);
    }

    @Override
    public void stop() {
        if (executor != null) {
            executor.shutdownNow();
        }
        if (garage != null) {
            garage.stopGarage();
            if (garage.getSimulator() != null) {
                garage.getSimulator().stop();
            }
        }
        System.out.println("[SYSTEM] Dashboard closed. Shutting down all components...");
        System.exit(0);
    }

    private void redirectSystemOutToLog() {
        PrintStream ps = new PrintStream(new OutputStream() {
            StringBuilder buffer = new StringBuilder();
            private static final int MAX_LOG_ENTRIES = 100;

            @Override
            public void write(int b) {
                if (b == '\n') {
                    String text = buffer.toString();
                    buffer.setLength(0);

                    // Always print to original console
                    originalOut.println(text);

                    // Only add to UI log if it's a Garage.log() message
                    if (text.startsWith("[LOG SUCCESS]") || text.startsWith("[LOG ERROR]")) {
                        Platform.runLater(() -> {
                            String timestamp = LocalDateTime.now().format(formatter);
                            Text logEntry = new Text("[" + timestamp + "] " + text);

                            actionLogBox.getChildren().add(logEntry);
                            if (actionLogBox.getChildren().size() > MAX_LOG_ENTRIES) {
                                actionLogBox.getChildren().remove(0);
                            }

                            // Auto scroll
                            logScrollPane.setVvalue(1.0);
                        });
                    }
                } else if (b != '\r') {
                    buffer.append((char) b);
                }
            }
        });

        System.setOut(ps);
        System.setErr(ps);
    }

    @Override
    public void update(Observable o, Object arg) {
        Platform.runLater(this::refreshUI);
    }

    private void refreshUI() {
        renderSection();
        displaySensorInfo(this.focusedSensor);
    }

    /**
     * Launches the JavaFX application.
     *
     * @param args Command-line arguments
     */
    public static void main(String[] args) {
        launch(args);
    }
}