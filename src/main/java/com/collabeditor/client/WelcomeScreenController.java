package com.collabeditor.client;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Random;

import com.collabeditor.common.Comment;
import com.collabeditor.common.CursorPosition;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

public class WelcomeScreenController {

    @FXML
    private Button newDocButton;

    @FXML
    private Button browseButton;

    @FXML
    private Button joinButton;

    @FXML
    private TextField sessionCodeField;

    @FXML
    private ImageView newDocIcon;

    @FXML
    private ImageView browseIcon;

    @FXML
    private ImageView joinIcon;

    @FXML
    private void initialize() {
        newDocIcon.setImage(new Image(getClass().getResource("/icons/newDoc.png").toExternalForm()));
        browseIcon.setImage(new Image(getClass().getResource("/icons/browse.png").toExternalForm()));
        joinIcon.setImage(new Image(getClass().getResource("/icons/join.png").toExternalForm()));

        newDocButton.setOnAction(this::handleNewDoc);
        browseButton.setOnAction(this::handleBrowse);
        joinButton.setOnAction(this::handleJoinSession);
    }

    @FXML
    private void handleNewDoc(ActionEvent event) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/EditorScreen.fxml"));
            BorderPane root = loader.load();
            EditorScreenController controller = loader.getController();

            String userId = "user" + new Random().nextInt(1000);
            controller.setUserId(userId);
            controller.setIsEditor(true);

            JsonObject createSessionMsg = new JsonObject();
            createSessionMsg.addProperty("type", "CREATE_SESSION");
            createSessionMsg.addProperty("isEditor", true);
            createSessionMsg.addProperty("userId", userId);

            System.out.println("Creating new document with userId: " + userId);

            controller.setOnSessionReady(() -> {
                Platform.runLater(() -> {
                    System.out.println("Session ready callback triggered");
                    Stage stage = new Stage();
                    stage.setTitle("Collaborative Editor - New Document");
                    stage.setScene(new Scene(root));
                    stage.show();

                    ((Stage) newDocButton.getScene().getWindow()).close();
                });
            });

            controller.connectToServer(createSessionMsg);

        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void handleBrowse(ActionEvent event) {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Open File");
        fileChooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("All Supported Files", "*.txt", "*.cedit"),
                new FileChooser.ExtensionFilter("Collaborative Editor Files (with comments)", "*.cedit"),
                new FileChooser.ExtensionFilter("Text Files", "*.txt")
        );
        File selected = fileChooser.showOpenDialog(null);

        if (selected != null) {
            try {
                String content;
                JsonArray commentsArray = null;

                String fileName = selected.getName().toLowerCase();
                if (fileName.endsWith(".cedit")) {
                    try {

                        String fileContent = Files.readString(selected.toPath());
                        JsonObject jsonData = JsonParser.parseString(fileContent).getAsJsonObject();

                        content = jsonData.has("text") ? jsonData.get("text").getAsString() : "";

                        if (jsonData.has("comments")) {
                            commentsArray = jsonData.getAsJsonArray("comments");
                        }
                        

                        System.out.println("Imported .cedit file with "
                                + (commentsArray != null ? commentsArray.size() : 0) + " comments");
                    } catch (Exception e) {
                        System.out.println("Failed to parse .cedit file as JSON, treating as plain text");
                        content = Files.readString(selected.toPath());

                        Platform.runLater(() -> {
                            Alert alert = new Alert(Alert.AlertType.WARNING);
                            alert.setTitle("Import Warning");
                            alert.setHeaderText("Invalid .cedit File Format");
                            alert.setContentText("The file could not be parsed as a collaborative editor file. "
                                    + "It will be imported as plain text without comments.");
                            alert.showAndWait();
                        });
                    }
                } else {
                    content = Files.readString(selected.toPath());
                    System.out.println("Imported plain text file");
                }

                FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/EditorScreen.fxml"));
                BorderPane root = loader.load();
                EditorScreenController controller = loader.getController();

                String userId = "user" + new Random().nextInt(1000);
                controller.setUserId(userId);
                controller.setIsEditor(true);

                JsonObject createSessionMsg = new JsonObject();
                createSessionMsg.addProperty("type", "CREATE_SESSION");
                createSessionMsg.addProperty("content", content);
                createSessionMsg.addProperty("isEditor", true);

                controller.connectToServer(createSessionMsg);

                JsonArray finalCommentsArray = commentsArray;

                controller.setOnSessionReady(() -> {
                    Platform.runLater(() -> {
                        if (finalCommentsArray != null && finalCommentsArray.size() > 0) {
                            for (JsonElement commentElement : finalCommentsArray) {
                                JsonObject commentObj = commentElement.getAsJsonObject();

                                String commentUserId = commentObj.get("userId").getAsString();
                                String commentContent = commentObj.get("content").getAsString();

                                JsonObject positionObj = commentObj.getAsJsonObject("position");
                                int line = positionObj.get("line").getAsInt();
                                int column = positionObj.get("column").getAsInt();

                                CursorPosition position = new CursorPosition(line, column);
                                Comment comment = new Comment(commentUserId, commentContent, position);

                                controller.addImportedComment(comment);
                            }
                        }

                        Stage stage = new Stage();
                        stage.setTitle("Collaborative Editor - Imported");
                        stage.setScene(new Scene(root));
                        stage.show();

                        ((Stage) browseButton.getScene().getWindow()).close();
                    });
                });

            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    @FXML
    private void handleJoinSession(ActionEvent event) {
        String code = sessionCodeField.getText();
        if (code == null || code.isEmpty()) {
            return;
        }

        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/EditorScreen.fxml"));
            BorderPane root = loader.load();
            EditorScreenController controller = loader.getController();

            String userId = "user" + new Random().nextInt(1000);
            controller.setUserId(userId);
            controller.setIsEditor(false);

            JsonObject joinMsg = new JsonObject();
            joinMsg.addProperty("type", "JOIN");
            joinMsg.addProperty("code", code);
            joinMsg.addProperty("userId", userId);

            controller.connectToServer(joinMsg);

            controller.setOnSessionReady(() -> {
                Platform.runLater(() -> {
                    Stage stage = new Stage();
                    stage.setTitle("Collaborative Editor - Joined");
                    stage.setScene(new Scene(root));
                    stage.show();

                    ((Stage) joinButton.getScene().getWindow()).close();
                });
            });

        } catch (IOException e) {
            e.printStackTrace();
        }
    }

}
