package com.ijse.gdse73.interactivewhiteboard;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import java.io.*;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

public class WhiteboardClient2 extends Application {

    private PrintWriter out;
    private BufferedReader in;
    private Socket socket;

    private Canvas canvas;
    private GraphicsContext gc;
    private ColorPicker colorPicker;
    private Slider brushSlider;
    private Label statusLabel;
    private TextField usernameField;
    private double lastX, lastY;
    private Map<String, Point2D> otherLastPos = new HashMap<>();

    private String username = "user";
    private Color myColor = Color.BLACK;

    @Override
    public void start(Stage stage) {
        canvas = new Canvas(800, 600);
        gc = canvas.getGraphicsContext2D();
        clearLocalCanvas();

        colorPicker = new ColorPicker(Color.BLUE);
        brushSlider = new Slider(1, 30, 4);
        usernameField = new TextField("user" + (int)(Math.random()*1000));
        statusLabel = new Label("Not connected");

        Button connectBtn = new Button("Connect");
        Button disconnectBtn = new Button("Disconnect");
        Button clearBtn = new Button("Clear");

        HBox controls = new HBox(8,
                new Label("Name:"), usernameField,
                new Label("Color:"), colorPicker,
                new Label("Brush:"), brushSlider,
                connectBtn, disconnectBtn, clearBtn, statusLabel);
        controls.setPadding(new Insets(8));

        VBox root = new VBox(controls, canvas);
        VBox.setVgrow(canvas, Priority.ALWAYS);

        // Canvas mouse handlers
        canvas.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
            myColor = colorPicker.getValue();
            username = usernameField.getText().trim();
            lastX = e.getX();
            lastY = e.getY();
            gc.setLineWidth(brushSlider.getValue());
            gc.setStroke(myColor);
            gc.beginPath();
            gc.moveTo(lastX, lastY);
            gc.stroke();

            // send pressed as DRAW with dragging=0
            sendIfConnected(String.format("DRAW|%s|%d,%d,%d|%f|%f|%f|0",
                    username,
                    (int)(myColor.getRed()*255), (int)(myColor.getGreen()*255), (int)(myColor.getBlue()*255),
                    brushSlider.getValue(),
                    lastX, lastY));
        });

        canvas.addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
            double x = e.getX();
            double y = e.getY();
            gc.setLineWidth(brushSlider.getValue());
            gc.setStroke(myColor);
            gc.strokeLine(lastX, lastY, x, y);
            lastX = x;
            lastY = y;

            // send dragging event
            sendIfConnected(String.format("DRAW|%s|%d,%d,%d|%f|%f|%f|1",
                    username,
                    (int)(myColor.getRed()*255), (int)(myColor.getGreen()*255), (int)(myColor.getBlue()*255),
                    brushSlider.getValue(),
                    x, y));
        });

        clearBtn.setOnAction(e -> {
            clearLocalCanvas();
            sendIfConnected("CLEAR|" + username);
        });

        connectBtn.setOnAction(e -> {
            String host = "localhost"; // allow changing if you like
            int port = 55555;
            connectToServer(host, port);
        });

        disconnectBtn.setOnAction(e -> {
            sendIfConnected("QUIT|" + username);
            closeConnection();
        });

        stage.setScene(new Scene(root));
        stage.setTitle("Collaborative Whiteboard Client");
        stage.setOnCloseRequest(e -> {
            sendIfConnected("QUIT|" + username);
            closeConnection();
        });
        stage.show();
    }

    private void clearLocalCanvas() {
        Platform.runLater(() -> {
            gc.setFill(Color.WHITE);
            gc.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
        });
    }

    private void connectToServer(String host, int port) {
        if (socket != null && socket.isConnected()) {
            statusLabel.setText("Already connected");
            return;
        }

        try {
            socket = new Socket(host, port);
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
            username = usernameField.getText().trim();
            myColor = colorPicker.getValue();

            // send JOIN
            out.println(String.format("JOIN|%s|%d,%d,%d",
                    username,
                    (int)(myColor.getRed()*255), (int)(myColor.getGreen()*255), (int)(myColor.getBlue()*255)));

            statusLabel.setText("Connected to " + host + ":" + port);

            // start reader thread
            new Thread(this::readerLoop).start();
        } catch (IOException ex) {
            statusLabel.setText("Connection failed: " + ex.getMessage());
        }
    }

    private void readerLoop() {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                final String msg = line;
                Platform.runLater(() -> handleServerMessage(msg));
            }
        } catch (IOException e) {
            Platform.runLater(() -> statusLabel.setText("Disconnected: " + e.getMessage()));
        } finally {
            closeConnection();
        }
    }

    private void handleServerMessage(String msg) {
        // parse the protocol
        try {
            if (msg.startsWith("DRAW|")) {
                // DRAW|username|r,g,b|size|x|y|dragging
                String[] p = msg.split("\\|");
                if (p.length >= 7) {
                    String user = p[1];
                    String rgb = p[2];
                    double size = Double.parseDouble(p[3]);
                    double x = Double.parseDouble(p[4]);
                    double y = Double.parseDouble(p[5]);
                    boolean dragging = "1".equals(p[6]);

                    String[] comps = rgb.split(",");
                    Color c = Color.rgb(Integer.parseInt(comps[0]), Integer.parseInt(comps[1]), Integer.parseInt(comps[2]));

                    // draw other user's strokes
                    gc.setLineWidth(size);
                    gc.setStroke(c);

                    Point2D last = otherLastPos.get(user);
                    if (dragging && last != null) {
                        gc.strokeLine(last.getX(), last.getY(), x, y);
                    } else {
                        // start new dot/path
                        gc.beginPath();
                        gc.moveTo(x, y);
                        gc.stroke();
                    }
                    otherLastPos.put(user, new Point2D(x, y));
                }
            } else if (msg.startsWith("CLEAR|")) {
                // CLEAR|username
                clearLocalCanvas();
            } else if (msg.startsWith("JOIN|")) {
                // optionally show in status
                String[] p = msg.split("\\|", 3);
                statusLabel.setText("User joined: " + (p.length>1?p[1]:"unknown"));
            } else if (msg.startsWith("QUIT|")) {
                String[] p = msg.split("\\|", 2);
                statusLabel.setText("User left: " + (p.length>1?p[1]:"unknown"));
            } else {
                // unknown
            }
        } catch (Exception ex) {
            System.out.println("Parse error: " + ex.getMessage() + " for message: " + msg);
        }
    }

    private void sendIfConnected(String message) {
        if (out != null) {
            out.println(message);
        } else {
            statusLabel.setText("Not connected");
        }
    }

    private void closeConnection() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {}
        socket = null;
        out = null;
        in = null;
        Platform.runLater(() -> statusLabel.setText("Disconnected"));
    }

    public static void main(String[] args) {
        launch(args);
    }
}
