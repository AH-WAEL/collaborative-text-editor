package com.collabeditor.client;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

import com.collabeditor.common.Comment;
import com.collabeditor.common.CursorPosition;
import com.collabeditor.crdt.CRDTOperation;
import com.collabeditor.crdt.CRDTOperation.OperationType;
import com.collabeditor.crdt.CRDTTree;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Bounds;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;
import javafx.stage.Popup;
import javafx.stage.Stage;

public class EditorScreenController {

    @FXML
    private TextArea editorTextArea;

    @FXML
    private TextField viewerCodeField;

    @FXML
    private TextField editorCodeField;

    @FXML
    private ListView<HBox> activeUsersList;

    @FXML
    private Button undoButton;

    @FXML
    private Button redoButton;

    @FXML
    private Button exportButton;

    @FXML
    private Button copyViewerButton;

    @FXML
    private Button copyEditorButton;

    @FXML
    private Button commentButton;

    @FXML
    private ListView<HBox> commentsList;

    @FXML
    private Label activeUsersCountLabel;

    @FXML
    private Label commentsCountLabel;

    private String userId;
    private boolean isEditor;
    private final Map<String, Popup> remoteCursors = new HashMap<>();
    private final Map<String, Color> userColors = new HashMap<>();
    private CRDTTree crdtTree = new CRDTTree();
    private final AtomicBoolean isRemoteChange = new AtomicBoolean(false);
    private boolean suppressChangeListener = false;
    private int lamportClock = 0;
    private Runnable onSessionReady;
    private WebSocket webSocket;

    private final CommentManager commentManager = new CommentManager();

    private final UndoRedoManager undoRedoManager = new UndoRedoManager(5);

    public EditorScreenController() {
    }

    @FXML
    public void initialize() {
        undoButton.setGraphic(loadIcon("/Icons/undo.png", 20));
        redoButton.setGraphic(loadIcon("/Icons/redo.png", 20));
        undoButton.setOnAction(e -> handleUndo());
        redoButton.setOnAction(e -> handleRedo());

        updateActiveUsersCount(0);
        updateCommentsCount(0);
        // Set action handler for the comment button
        commentButton.setOnAction(e -> showAddCommentDialog());

        // Set action handler for copying editor code to clipboard
        copyEditorButton.setOnAction(e -> {
            String code = editorCodeField.getText();
            if (code != null && !code.isEmpty()) {
                copyToClipboard(code);
            }
        });

        copyViewerButton.setOnAction(e -> {
            String code = viewerCodeField.getText();
            if (code != null && !code.isEmpty()) {
                copyToClipboard(code);
            }
        });

        Platform.runLater(() -> {
            if (editorTextArea != null && editorTextArea.getScene() != null
                    && editorTextArea.getScene().getWindow() != null) {
                Stage stage = (Stage) editorTextArea.getScene().getWindow();
                stage.setOnCloseRequest(event -> {
                    try {
                        if (webSocket != null && webSocket.isOpen()) {
                            webSocket.close();
                        }
                    } catch (Exception e) {
                        System.out.println("Error closing WebSocket: " + e.getMessage());
                    }
                });
            }
        });

        exportButton.setOnAction(event -> {
            FileChooser fileChooser = new FileChooser();
            fileChooser.setTitle("Export Document");
            fileChooser.getExtensionFilters().addAll(
                    new FileChooser.ExtensionFilter("All Supported Files", "*.txt", "*.cedit"),
                    new FileChooser.ExtensionFilter("Collaborative Editor Files (with comments)", "*.cedit"),
                    new FileChooser.ExtensionFilter("Text Files", "*.txt")
            );
            File file = fileChooser.showSaveDialog(editorTextArea.getScene().getWindow());

            if (file != null) {
                try {
                    String extension = getFileExtension(file.getName());
                    boolean hasComments = !commentManager.getComments().isEmpty();

                    if ("cedit".equalsIgnoreCase(extension) || hasComments) {
                        if (hasComments && !"cedit".equalsIgnoreCase(extension)) {
                            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
                            alert.setTitle("Export with Comments");
                            alert.setHeaderText("This document contains comments");
                            alert.setContentText("Comments can only be preserved in .cedit format. "
                                    + "Would you like to save as a .cedit file instead?");

                            Optional<ButtonType> result = alert.showAndWait();
                            if (result.isPresent() && result.get() == ButtonType.OK) {
                                if (!"cedit".equalsIgnoreCase(extension)) {
                                    file = new File(file.getAbsolutePath() + ".cedit");
                                }
                                exportWithComments(file);
                            } else {
                                try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
                                    writer.write(editorTextArea.getText());
                                }
                            }
                        } else {
                            exportWithComments(file);
                        }
                    } else {
                        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
                            writer.write(editorTextArea.getText());
                        }
                    }
                } catch (IOException e) {
                    Alert alert = new Alert(Alert.AlertType.ERROR);
                    alert.setTitle("Export Error");
                    alert.setHeaderText("Failed to export document");
                    alert.setContentText(e.getMessage());
                    alert.showAndWait();
                }
            }
        });

        editorTextArea.textProperty().addListener((obs, oldText, newText) -> {
            if (!isRemoteChange.get() && !suppressChangeListener) {
                if (newText != null && !isAsciiString(newText)) {
                    Platform.runLater(() -> {
                        suppressChangeListener = true;
                        try {
                            editorTextArea.setText(oldText);
                            showWarning("Non-ASCII characters detected",
                                    "Only ASCII characters are allowed in this editor.");
                        } finally {
                            suppressChangeListener = false;
                        }
                    });
                } else {
                    handleLocalChange(oldText, newText);
                }
            }
        });

        editorTextArea.caretPositionProperty().addListener((obs, oldPos, newPos) -> {
            if (webSocket != null && webSocket.isOpen()) {
                JsonObject data = new JsonObject();
                data.addProperty("type", "cursor_update");
                data.addProperty("position", newPos.intValue());
                send(data.toString());
            }
        });
    }

    public void setUserId(String userId) {
        this.userId = userId;
        undoRedoManager.setUserId(userId);
    }

    public void setIsEditor(boolean isEditor) {
        this.isEditor = isEditor;
        editorTextArea.setEditable(isEditor);

        editorCodeField.setVisible(isEditor);
        editorCodeField.setManaged(isEditor);

        copyEditorButton.setVisible(isEditor);
        copyEditorButton.setManaged(isEditor);

        commentButton.setDisable(!isEditor);

        updateUndoRedoButtons();
    }

    public void connectToServer(JsonObject initialMessage) {
        try {
            System.out.println("Connecting to WebSocket server...");
            URI serverUri = URI.create("ws://localhost:8080");
            this.webSocket = new WebSocket(serverUri, this);

            if (initialMessage == null || !initialMessage.has("type")) {
                showError("Invalid message format.");
                return;
            }

            String type = initialMessage.get("type").getAsString();
            initialMessage.remove("type");

            JsonObject data = initialMessage.deepCopy();
            data.addProperty("userId", userId);
            if (type.equals("CREATE_SESSION")) {
                data.addProperty("isEditor", isEditor);
            }

            JsonObject wrapper = new JsonObject();
            wrapper.addProperty("type", type);
            wrapper.add("data", data);

            this.webSocket.connect();

            this.webSocket.addConnectListener(() -> {
                System.out.println("Sending initial message: " + wrapper);
                this.webSocket.send(wrapper.toString());
            });

        } catch (Exception e) {
            e.printStackTrace();
            showError("Failed to connect to server: " + e.getMessage());
        }
    }

    public void setOnSessionReady(Runnable callback) {
        this.onSessionReady = callback;
    }

    public void send(String message) {
        if (webSocket != null && webSocket.isOpen()) {
            webSocket.send(message);
        } else {
            System.err.println("Cannot send message: WebSocket is not connected");
        }
    }

    public void handleSessionCreated(JsonObject json) {
        System.out.println("Session created/joined: " + json.toString());

        Platform.runLater(() -> {
            try {
                if (!json.has("editorCode") || !json.has("viewerCode")) {
                    showError("Server response missing session codes");
                    return;
                }

                String editorCode = json.get("editorCode").getAsString();
                String viewerCode = json.get("viewerCode").getAsString();

                System.out.println("Setting session codes - Editor: " + editorCode + ", Viewer: " + viewerCode);
                editorCodeField.setText(editorCode);
                viewerCodeField.setText(viewerCode);

                if (json.has("sessionId") && webSocket != null) {
                    String sessionId = json.get("sessionId").getAsString();
                    webSocket.setSessionId(sessionId);
                }

                boolean joinedAsEditor = json.has("isEditor")
                        ? json.get("isEditor").getAsBoolean()
                        : (json.has("userId") && json.get("userId").getAsString().equals(userId));

                setIsEditor(joinedAsEditor);

                if (json.has("content")) {
                    String content = json.get("content").getAsString();
                    try {
                        suppressChangeListener = true;
                        editorTextArea.setText(content);

                        crdtTree = new CRDTTree();

                        if (json.has("nodeIds")) {
                            JsonArray nodeIds = json.getAsJsonArray("nodeIds");
                            System.out.println("Received " + nodeIds.size() + " node IDs from server");

                            for (int i = 0; i < nodeIds.size(); i++) {
                                JsonObject posInfo = nodeIds.get(i).getAsJsonObject();
                                int position = posInfo.get("position").getAsInt();
                                String nodeId = posInfo.get("nodeId").getAsString();
                                String charStr = posInfo.get("character").getAsString();
                                char character = charStr.charAt(0);

                                crdtTree.insert(position, character, nodeId, "root");
                                System.out.println("Initialized character '" + character + "' at position " + position + " with nodeId: " + nodeId);
                            }
                        } else {
                            System.out.println("No node IDs received from server, generating locally");
                            for (int i = 0; i < content.length(); i++) {

                                String nodeId = "node_" + i + "_" + (int) content.charAt(i);
                                crdtTree.insert(i, content.charAt(i), nodeId, "root");
                                System.out.println("Locally initialized character '" + content.charAt(i) + "' at position " + i + " with nodeId: " + nodeId);
                            }
                        }

                        System.out.println("CRDT tree initialized with " + content.length() + " characters");
                    } finally {
                        suppressChangeListener = false;
                    }
                }

                undoRedoManager.clear();
                updateUndoRedoButtons();

                System.out.println("Session ready, calling onSessionReady callback");
                if (onSessionReady != null) {
                    onSessionReady.run();
                } else {
                    System.out.println("Warning: onSessionReady callback is null");
                }

            } catch (Exception e) {
                e.printStackTrace();
                showError("Failed to process session data: " + e.getMessage());
            }
        });
    }

    public void applyRemoteOperation(CRDTOperation op) {
        if (op == null) {
            System.err.println("Cannot apply null operation");
            return;
        }

        if (op.getUserId() != null && op.getUserId().equals(userId)) {
            System.out.println("Skipping operation from self: " + op);
            return;
        }

        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> applyRemoteOperation(op));
            return;
        }

        try {
            isRemoteChange.set(true);

            if (op.getType() == OperationType.INSERT && op.getCharacter() != null && op.getCharacter() > 127) {
                System.out.println("Rejecting remote operation with non-ASCII character: " + op);
                return;
            }

            System.out.println("Applying remote operation: " + op);

            if (op.getType() == OperationType.DELETE) {
                String nodeId = op.getNodeId();
                int position = crdtTree.findVisibleIndexById(nodeId);
                System.out.println("Deleting node with ID: " + nodeId + " found at position: " + position);

                if (position == -1) {
                    System.err.println("WARNING: Could not find node with ID: " + nodeId + " in local CRDT tree");
                    String text = crdtTree.toString();
                    System.out.println("Current text: '" + text + "'");
                    for (int i = 0; i < text.length(); i++) {
                        String id = crdtTree.getNodeIdAt(i);
                        System.out.println("Position " + i + ": '" + text.charAt(i) + "' with nodeId: " + id);
                    }
                }
            }

            crdtTree.applyOperation(op);

            String updated = crdtTree.toString();
            System.out.println("Updated text after operation: '" + updated + "'");

            if (!isAsciiString(updated)) {
                System.err.println("Warning: Remote operation resulted in non-ASCII text. Sanitizing...");
                updated = sanitizeToAscii(updated);
            }

            editorTextArea.setText(updated);
        } finally {
            isRemoteChange.set(false);
        }
    }

    private void handleLocalChange(String oldText, String newText) {
        if (oldText == null || newText == null) {
            return;
        }

        int commonPrefixLength = 0;
        int minLength = Math.min(oldText.length(), newText.length());
        while (commonPrefixLength < minLength
                && oldText.charAt(commonPrefixLength) == newText.charAt(commonPrefixLength)) {
            commonPrefixLength++;
        }

        int oldTextSuffixPos = oldText.length();
        int newTextSuffixPos = newText.length();
        while (oldTextSuffixPos > commonPrefixLength
                && newTextSuffixPos > commonPrefixLength
                && oldText.charAt(oldTextSuffixPos - 1) == newText.charAt(newTextSuffixPos - 1)) {
            oldTextSuffixPos--;
            newTextSuffixPos--;
        }

        boolean isSelectionDeletion = oldText.length() > newText.length()
                && (oldTextSuffixPos - commonPrefixLength) > 0;

        undoRedoManager.startOperationGroup();

        if (oldText.length() > newText.length()) {
            System.out.println("Deletion detected - checking for comments to track for undo/redo");
        }

        if (isSelectionDeletion) {
            List<String> nodeIds = new ArrayList<>();
            List<Character> deletedChars = new ArrayList<>();
            List<Integer> positions = new ArrayList<>();

            for (int i = commonPrefixLength; i < oldTextSuffixPos; i++) {
                String nodeId = crdtTree.getNodeIdAt(i);
                if (nodeId != null) {
                    nodeIds.add(nodeId);
                    deletedChars.add(oldText.charAt(i));
                    positions.add(i);
                }
            }

            System.out.println("Selection deletion: " + nodeIds.size() + " characters to delete");

            for (int j = 0; j < nodeIds.size(); j++) {
                int position = positions.get(j);
                CRDTOperation delOp = new CRDTOperation(
                        OperationType.DELETE,
                        position,
                        nodeIds.get(j),
                        "root",
                        ++lamportClock,
                        deletedChars.get(j),
                        userId);
                System.out.println("Sending DELETE operation for position " + position + ", nodeId: " + nodeIds.get(j));
                sendOperation(delOp);
                undoRedoManager.addOperation(delOp);
                applyOperation(delOp);

                removeCommentsAtPosition(position);
            }
        } else {
            for (int i = oldTextSuffixPos - 1; i >= commonPrefixLength; i--) {
                String nodeId = crdtTree.getNodeIdAt(i);
                if (nodeId != null) {
                    char deletedChar = oldText.charAt(i);

                    System.out.println("Preparing to delete character '" + deletedChar + "' at position " + i + " with nodeId: " + nodeId);

                    CRDTOperation delOp = new CRDTOperation(
                            OperationType.DELETE,
                            i,
                            nodeId,
                            "root",
                            ++lamportClock,
                            deletedChar,
                            userId);

                    System.out.println("Sending DELETE operation: " + delOp);
                    sendOperation(delOp);

                    System.out.println("Applying DELETE operation locally");
                    undoRedoManager.addOperation(delOp);
                    applyOperation(delOp);

                    removeCommentsAtPosition(i);
                } else {
                    System.err.println("WARNING: No nodeId found at position " + i + " for character '" + oldText.charAt(i) + "'");
                }
            }
        }

        for (int i = commonPrefixLength; i < newTextSuffixPos; i++) {
            String nodeId = "node_" + i + "_" + (int) newText.charAt(i) + "_" + System.currentTimeMillis();
            CRDTOperation insOp = new CRDTOperation(
                    OperationType.INSERT,
                    i,
                    nodeId,
                    "root",
                    ++lamportClock,
                    newText.charAt(i),
                    userId);
            System.out.println("Sending INSERT operation for position " + i + ", character: '" + newText.charAt(i) + "', nodeId: " + nodeId);
            sendOperation(insOp);
            undoRedoManager.addOperation(insOp);
            applyOperation(insOp);
        }

        undoRedoManager.endOperationGroup();
        updateUndoRedoButtons();
    }

    private void sendOperation(CRDTOperation op) {
        if (webSocket != null && webSocket.isOpen()) {
            System.out.println("Sending operation to server: " + op);
            webSocket.sendOperation(op);
        } else {
            System.err.println("Cannot send operation: WebSocket is not connected");
        }
    }

    private void handleUndo() {
        if (!isEditor) {
            return;
        }

        List<CRDTOperation> lastOps = undoRedoManager.undo();
        if (lastOps != null && !lastOps.isEmpty()) {
            try {
                suppressChangeListener = true;

                System.out.println("Undoing " + lastOps.size() + " operations");

                boolean checkCommentPositions = false;
                for (CRDTOperation op : lastOps) {
                    if (op.getType() == OperationType.INSERT) {
                        checkCommentPositions = true;
                        break;
                    }
                }

                Map<String, Comment> commentsToRemove = new HashMap<>();
                if (checkCommentPositions) {
                    String textBeforeUndo = editorTextArea.getText();

                    for (Map.Entry<String, Comment> entry : commentManager.getComments().entrySet()) {
                        Comment comment = entry.getValue();
                        CursorPosition commentPos = comment.getPosition();

                        int commentAbsPos = 0;
                        int line = 0;
                        int col = 0;

                        for (int i = 0; i < textBeforeUndo.length(); i++) {
                            if (line == commentPos.getLine() && col == commentPos.getColumn()) {
                                commentAbsPos = i;
                                break;
                            }

                            if (textBeforeUndo.charAt(i) == '\n') {
                                line++;
                                col = 0;
                            } else {
                                col++;
                            }
                        }

                        for (CRDTOperation op : lastOps) {
                            if (op.getType() == OperationType.INSERT) {

                                if (op.getPosition() == commentAbsPos || op.getPosition() < commentAbsPos) {
                                    commentsToRemove.put(entry.getKey(), comment);
                                    break;
                                }
                            }
                        }
                    }
                }

                for (CRDTOperation op : lastOps) {
                    CRDTOperation inverseOp = createInverseOperation(op);

                    if (inverseOp.getType() == OperationType.INSERT && inverseOp.getCharacter() == null) {
                        System.err.println("Warning: Cannot undo DELETE operation without character information");
                        continue;
                    }

                    inverseOp = new CRDTOperation(
                            inverseOp.getType(),
                            inverseOp.getPosition(),
                            inverseOp.getNodeId(),
                            inverseOp.getParentId(),
                            ++lamportClock,
                            inverseOp.getCharacter(),
                            userId);

                    System.out.println("Applying inverse operation: " + inverseOp);

                    applyOperation(inverseOp);

                    sendOperation(inverseOp);
                }

                for (Map.Entry<String, Comment> entry : commentsToRemove.entrySet()) {
                    String commentId = entry.getKey();
                    Comment comment = entry.getValue();

                    undoRedoManager.addComment(commentId, comment);

                    commentManager.removeComment(commentId);

                    if (webSocket != null && webSocket.isOpen()) {
                        JsonObject removeCommentJson = new JsonObject();
                        removeCommentJson.addProperty("type", "REMOVE_COMMENT");

                        JsonObject data = new JsonObject();
                        data.addProperty("userId", commentId);

                        removeCommentJson.add("data", data);

                        webSocket.send(removeCommentJson.toString());
                    }
                }

                Map<String, Comment> commentsToRestore = undoRedoManager.getUndoneComments();
                if (!commentsToRestore.isEmpty()) {
                    System.out.println("Restoring " + commentsToRestore.size() + " comments");

                    for (Map.Entry<String, Comment> entry : commentsToRestore.entrySet()) {
                        Comment comment = entry.getValue();

                        commentManager.addComment(comment);

                        if (webSocket != null && webSocket.isOpen()) {
                            JsonObject commentJson = new JsonObject();
                            commentJson.addProperty("type", "COMMENT");

                            JsonObject data = new JsonObject();
                            data.addProperty("userId", comment.getUserId());
                            data.addProperty("content", comment.getContent());

                            JsonObject positionJson = new JsonObject();
                            positionJson.addProperty("line", comment.getPosition().getLine());
                            positionJson.addProperty("column", comment.getPosition().getColumn());
                            data.add("position", positionJson);

                            commentJson.add("data", data);

                            webSocket.send(commentJson.toString());
                        }
                    }
                }

                if (!commentsToRemove.isEmpty() || !commentsToRestore.isEmpty()) {
                    updateCommentsListView();
                }
            } finally {
                suppressChangeListener = false;
            }

            updateUndoRedoButtons();
        }
    }

    private void handleRedo() {
        if (!isEditor) {
            return;
        }

        List<CRDTOperation> redoOps = undoRedoManager.redo();
        if (redoOps != null && !redoOps.isEmpty()) {
            try {
                suppressChangeListener = true;

                System.out.println("Redoing " + redoOps.size() + " operations");

                boolean checkCommentPositions = false;
                for (CRDTOperation op : redoOps) {
                    if (op.getType() == OperationType.DELETE) {
                        checkCommentPositions = true;
                        break;
                    }
                }

                Map<String, Comment> commentsToRemove = new HashMap<>();
                if (checkCommentPositions) {

                    String textBeforeRedo = editorTextArea.getText();

                    for (Map.Entry<String, Comment> entry : commentManager.getComments().entrySet()) {
                        Comment comment = entry.getValue();
                        CursorPosition commentPos = comment.getPosition();

                        int commentAbsPos = 0;
                        int line = 0;
                        int col = 0;

                        for (int i = 0; i < textBeforeRedo.length(); i++) {
                            if (line == commentPos.getLine() && col == commentPos.getColumn()) {
                                commentAbsPos = i;
                                break;
                            }

                            if (textBeforeRedo.charAt(i) == '\n') {
                                line++;
                                col = 0;
                            } else {
                                col++;
                            }
                        }

                        for (CRDTOperation op : redoOps) {
                            if (op.getType() == OperationType.DELETE) {
                                if (op.getPosition() == commentAbsPos || op.getPosition() < commentAbsPos) {
                                    commentsToRemove.put(entry.getKey(), comment);
                                    break;
                                }
                            }
                        }
                    }
                }

                for (CRDTOperation op : redoOps) {
                    CRDTOperation newRedoOp = new CRDTOperation(
                            op.getType(),
                            op.getPosition(),
                            op.getNodeId(),
                            op.getParentId(),
                            ++lamportClock,
                            op.getCharacter(),
                            userId);

                    System.out.println("Applying redo operation: " + newRedoOp);

                    applyOperation(newRedoOp);

                    sendOperation(newRedoOp);
                }

                for (Map.Entry<String, Comment> entry : commentsToRemove.entrySet()) {
                    String commentUserId = entry.getKey();
                    Comment comment = entry.getValue();

                    undoRedoManager.addComment(commentUserId, comment);

                    commentManager.removeComment(commentUserId);

                    if (webSocket != null && webSocket.isOpen()) {
                        JsonObject removeCommentJson = new JsonObject();
                        removeCommentJson.addProperty("type", "REMOVE_COMMENT");

                        JsonObject data = new JsonObject();
                        data.addProperty("userId", commentUserId);

                        removeCommentJson.add("data", data);

                        webSocket.send(removeCommentJson.toString());
                    }
                }

                Map<String, Comment> commentsToRestore = undoRedoManager.getRedoneComments();
                if (!commentsToRestore.isEmpty()) {
                    System.out.println("Restoring " + commentsToRestore.size() + " comments during redo");

                    for (Map.Entry<String, Comment> entry : commentsToRestore.entrySet()) {
                        Comment comment = entry.getValue();

                        commentManager.addComment(comment);

                        if (webSocket != null && webSocket.isOpen()) {
                            JsonObject commentJson = new JsonObject();
                            commentJson.addProperty("type", "COMMENT");

                            JsonObject data = new JsonObject();
                            data.addProperty("userId", comment.getUserId());
                            data.addProperty("content", comment.getContent());

                            JsonObject positionJson = new JsonObject();
                            positionJson.addProperty("line", comment.getPosition().getLine());
                            positionJson.addProperty("column", comment.getPosition().getColumn());
                            data.add("position", positionJson);

                            commentJson.add("data", data);

                            webSocket.send(commentJson.toString());
                        }
                    }
                }

                if (!commentsToRemove.isEmpty() || !commentsToRestore.isEmpty()) {
                    updateCommentsListView();
                }
            } finally {
                suppressChangeListener = false;
            }

            updateUndoRedoButtons();
        }
    }

    private CRDTOperation createInverseOperation(CRDTOperation op) {
        if (op.getType() == OperationType.INSERT) {
            return new CRDTOperation(
                    OperationType.DELETE,
                    op.getPosition(),
                    op.getNodeId(),
                    op.getParentId(),
                    op.getLamportClock(),
                    op.getCharacter());
        } else {

            if (op.getCharacter() == null) {
                System.err.println("Warning: DELETE operation has no character information for undo");
            }

            return new CRDTOperation(
                    OperationType.INSERT,
                    op.getPosition(),
                    op.getNodeId(),
                    op.getParentId(),
                    op.getLamportClock(),
                    op.getCharacter());
        }
    }

    private void applyOperation(CRDTOperation op) {
        try {
            suppressChangeListener = true;

            System.out.println("Applying operation to CRDT tree: " + op);

            if (op.getType() == OperationType.DELETE) {
                String nodeId = op.getNodeId();
                System.out.println("Deleting node with ID: " + nodeId + " at position: " + op.getPosition());
            }

            crdtTree.applyOperation(op);

            String updated = crdtTree.toString();
            System.out.println("Updated text after operation: '" + updated + "'");

            editorTextArea.setText(updated);

            if (!isRemoteChange.get()) {
                if (op.getType() == OperationType.INSERT) {
                    editorTextArea.positionCaret(Math.min(op.getPosition() + 1, updated.length()));
                } else {
                    editorTextArea.positionCaret(Math.min(op.getPosition(), updated.length()));
                }
            }

        } finally {
            suppressChangeListener = false;
        }
    }

    private void updateUndoRedoButtons() {
        Platform.runLater(() -> {
            if (!isEditor) {
                undoButton.setDisable(true);
                redoButton.setDisable(true);
            } else {
                undoButton.setDisable(!undoRedoManager.canUndo());
                redoButton.setDisable(!undoRedoManager.canRedo());
            }
        });
    }

    private void showError(String message) {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Error");
            alert.setHeaderText("Connection Error");
            alert.setContentText(message);
            alert.showAndWait();
        });
    }

    private void showAddCommentDialog() {
        int caretPosition = editorTextArea.getCaretPosition();

        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("Add Comment");
        dialog.setHeaderText("Add a comment at the current cursor position");

        ButtonType addButtonType = new ButtonType("Add", ButtonType.OK.getButtonData());
        dialog.getDialogPane().getButtonTypes().addAll(addButtonType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);

        TextArea commentTextArea = new TextArea();
        commentTextArea.setPromptText("Enter your comment here");
        commentTextArea.setPrefRowCount(5);

        grid.add(new Label("Comment:"), 0, 0);
        grid.add(commentTextArea, 1, 0);
        GridPane.setHgrow(commentTextArea, Priority.ALWAYS);

        dialog.getDialogPane().setContent(grid);

        Platform.runLater(commentTextArea::requestFocus);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == addButtonType) {
                return commentTextArea.getText();
            }
            return null;
        });

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(commentText -> {
            if (!commentText.trim().isEmpty()) {
                addComment(commentText, caretPosition);
            }
        });
    }

    private void addComment(String commentText, int position) {
        String text = editorTextArea.getText();
        int line = 0;
        int column = 0;

        for (int i = 0; i < position && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
                column = 0;
            } else {
                column++;
            }
        }

        CursorPosition cursorPosition = new CursorPosition(line, column);

        Comment comment = new Comment(userId, commentText, cursorPosition);

        commentManager.addComment(comment);

        undoRedoManager.addComment(userId, comment);

        updateCommentsListView();

        if (webSocket != null && webSocket.isOpen()) {
            JsonObject commentJson = new JsonObject();
            commentJson.addProperty("type", "COMMENT");

            JsonObject data = new JsonObject();
            data.addProperty("userId", userId);
            data.addProperty("content", commentText);

            JsonObject positionJson = new JsonObject();
            positionJson.addProperty("line", line);
            positionJson.addProperty("column", column);
            data.add("position", positionJson);

            commentJson.add("data", data);

            webSocket.send(commentJson.toString());
        }

        System.out.println("Added comment at position: " + position + " (line: " + line + ", column: " + column + ")");
    }

    public void handleComment(JsonObject commentJson) {
        if (commentJson == null) {
            System.err.println("Comment JSON is null");
            return;
        }

        try {
            System.out.println("Processing comment JSON: " + commentJson);

            String commentUserId;
            String content;
            JsonObject positionJson;

            if (commentJson.has("userId") && commentJson.has("content") && commentJson.has("position")) {

                commentUserId = commentJson.get("userId").getAsString();
                content = commentJson.get("content").getAsString();
                positionJson = commentJson.getAsJsonObject("position");
            } else {
                System.err.println("Comment JSON missing required fields: " + commentJson);
                return;
            }

            int line = positionJson.get("line").getAsInt();
            int column = positionJson.get("column").getAsInt();

            CursorPosition position = new CursorPosition(line, column);
            Comment comment = new Comment(commentUserId, content, position);

            System.out.println("Created comment object: " + commentUserId + ", " + content + ", at line " + line + ", column " + column);

            commentManager.addComment(comment);

            undoRedoManager.addComment(commentUserId, comment);

            updateCommentsListView();
        } catch (Exception e) {
            System.err.println("Error handling comment: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public void removeComment(String commentUserId) {
        System.out.println("Removing comment from user: " + commentUserId);
        commentManager.removeComment(commentUserId);
        updateCommentsListView();
    }

    public void addImportedComment(Comment comment) {
        System.out.println("Adding imported comment from user: " + comment.getUserId());

        commentManager.addComment(comment);

        undoRedoManager.addComment(comment.getUserId(), comment);

        updateCommentsListView();

        if (webSocket != null && webSocket.isOpen()) {
            JsonObject commentJson = new JsonObject();
            commentJson.addProperty("type", "COMMENT");

            JsonObject data = new JsonObject();
            data.addProperty("userId", comment.getUserId());
            data.addProperty("content", comment.getContent());

            JsonObject positionJson = new JsonObject();
            positionJson.addProperty("line", comment.getPosition().getLine());
            positionJson.addProperty("column", comment.getPosition().getColumn());
            data.add("position", positionJson);

            commentJson.add("data", data);

            webSocket.send(commentJson.toString());
        }
    }

    private void updateCommentsListView() {
        Platform.runLater(() -> {
            commentsList.getItems().clear();

            int commentsCount = commentManager.getComments().size();
            System.out.println("Updating comments list view with " + commentsCount + " comments");

            updateCommentsCount(commentsCount);

            for (Comment comment : commentManager.getComments().values()) {
                System.out.println("Adding comment from " + comment.getUserId() + ": " + comment.getContent());
                HBox commentRow = createCommentRow(comment);
                commentsList.getItems().add(commentRow);
            }
        });
    }

    private HBox createCommentRow(Comment comment) {
        Text userText = new Text(comment.getUserId());
        userText.setStyle("-fx-font-weight: bold;");

        CursorPosition pos = comment.getPosition();
        Text positionText = new Text(String.format("(L:%d, C:%d)", pos.getLine() + 1, pos.getColumn() + 1));
        positionText.setStyle("-fx-font-style: italic; -fx-fill: #757575;");

        String commentText = comment.getContent();
        if (commentText.length() > 20) {
            commentText = commentText.substring(0, 17) + "...";
        }
        Text contentText = new Text(commentText);

        VBox details = new VBox(2, userText, positionText);

        HBox row = new HBox(5, loadIcon("/Icons/comment.png", 16), details, contentText);
        row.setOnMouseClicked(e -> showCommentDetails(comment));

        return row;
    }

    private void showCommentDetails(Comment comment) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Comment Details");
        alert.setHeaderText("Comment from " + comment.getUserId());

        TextArea contentArea = new TextArea(comment.getContent());
        contentArea.setEditable(false);
        contentArea.setWrapText(true);
        contentArea.setPrefHeight(100);

        CursorPosition pos = comment.getPosition();
        Label positionLabel = new Label(String.format("Position: Line %d, Column %d",
                pos.getLine() + 1, pos.getColumn() + 1));

        VBox content = new VBox(10, positionLabel, contentArea);
        alert.getDialogPane().setContent(content);

        ButtonType jumpButton = new ButtonType("Jump to Position");
        alert.getButtonTypes().add(jumpButton);

        Optional<ButtonType> result = alert.showAndWait();
        if (result.isPresent() && result.get() == jumpButton) {
            jumpToPosition(pos);
        }
    }

    private void jumpToPosition(CursorPosition position) {
        String text = editorTextArea.getText();
        int caretPosition = 0;
        int currentLine = 0;

        for (int i = 0; i < text.length(); i++) {
            if (currentLine == position.getLine()) {
                if (i - caretPosition >= position.getColumn()) {
                    caretPosition = i;
                    break;
                }
            }

            if (text.charAt(i) == '\n') {
                currentLine++;
                caretPosition = i + 1;
            }
        }

        editorTextArea.positionCaret(caretPosition);
        editorTextArea.requestFocus();
    }

    private void removeCommentsAtPosition(int position) {
        String text = editorTextArea.getText();
        int line = 0;
        int column = 0;

        for (int i = 0; i < position && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
                column = 0;
            } else {
                column++;
            }
        }

        List<String> commentsToRemove = new ArrayList<>();
        Map<String, Comment> removedComments = new HashMap<>();

        for (Map.Entry<String, Comment> entry : commentManager.getComments().entrySet()) {
            Comment comment = entry.getValue();
            CursorPosition commentPos = comment.getPosition();

            if (commentPos.getLine() == line && commentPos.getColumn() == column) {
                commentsToRemove.add(entry.getKey());
                removedComments.put(entry.getKey(), comment);
                System.out.println("Removing comment at exact position: " + line + "," + column);
            } else if (commentPos.getLine() == line && commentPos.getColumn() > column) {
                commentsToRemove.add(entry.getKey());
                removedComments.put(entry.getKey(), comment);
                System.out.println("Removing comment after position on same line: " + line + "," + column);
            } else if (commentPos.getLine() > line) {
                commentsToRemove.add(entry.getKey());
                removedComments.put(entry.getKey(), comment);
                System.out.println("Removing comment on line after position: " + line + "," + column);
            }
        }

        for (Map.Entry<String, Comment> entry : removedComments.entrySet()) {
            undoRedoManager.addComment(entry.getKey(), entry.getValue());
        }

        for (String commentUserId : commentsToRemove) {
            commentManager.removeComment(commentUserId);
        }

        if (!commentsToRemove.isEmpty()) {
            updateCommentsListView();

            if (webSocket != null && webSocket.isOpen()) {
                for (String commentUserId : commentsToRemove) {
                    JsonObject removeCommentJson = new JsonObject();
                    removeCommentJson.addProperty("type", "REMOVE_COMMENT");

                    JsonObject data = new JsonObject();
                    data.addProperty("userId", commentUserId);

                    removeCommentJson.add("data", data);

                    webSocket.send(removeCommentJson.toString());
                }
            }
        }
    }

    public void handleActiveUsers(JsonObject json) {
        if (!json.has("users")) {
            System.err.println("Active users message missing users array");
            return;
        }

        JsonArray users = json.getAsJsonArray("users");
        System.out.println("Received active users list with " + users.size() + " users");

        updateActiveUsersCount(users.size());

        Platform.runLater(() -> {
            activeUsersList.getItems().clear();
            for (JsonElement user : users) {
                JsonObject userObj = user.getAsJsonObject();
                String remoteUserId = userObj.get("userId").getAsString();
                boolean isUserEditor = userObj.get("isEditor").getAsBoolean();

                String displayName = remoteUserId;
                if (remoteUserId.equals(this.userId)) {
                    displayName += " (you)";
                } else {
                    displayName += isUserEditor ? " (editor)" : " (viewer)";
                }

                System.out.println("Adding user to active list UI: " + displayName);
                addUserToActiveList(displayName);
            }
        });
    }

    public void setSessionCodes(String viewerCode, String editorCode) {
        viewerCodeField.setText(viewerCode);
        editorCodeField.setText(editorCode);
    }

    public void setEditorContent(String content) {
        try {
            suppressChangeListener = true;
            editorTextArea.setText(content);
        } finally {
            suppressChangeListener = false;
        }
    }

    public String getSessionCode() {
        return editorCodeField.getText() != null ? editorCodeField.getText() : "";
    }

    public String getUserId() {
        return userId;
    }

    public void addUserToActiveList(String userId) {
        HBox row = createUserRow(userId);
        Platform.runLater(() -> activeUsersList.getItems().add(row));
    }

    public void showRemoteCursor(String userId, int position) {
        if (remoteCursors.containsKey(userId)) {
            remoteCursors.get(userId).hide();
        }

        if (userId.equals(this.userId)) {
            return;
        }

        if (!userColors.containsKey(userId)) {
            Random random = new Random(userId.hashCode());
            userColors.put(userId, Color.rgb(
                    100 + random.nextInt(155),
                    100 + random.nextInt(155),
                    100 + random.nextInt(155)));
        }

        Popup popup = new Popup();
        popup.setAutoHide(false);

        VBox cursorBox = new VBox(2);
        cursorBox.setAlignment(javafx.geometry.Pos.CENTER);

        Text usernameText = new Text(userId.substring(0, Math.min(8, userId.length())));
        usernameText.setFill(userColors.get(userId));
        usernameText.setStyle("-fx-font-size: 10px;");

        Text cursor = new Text("│");
        cursor.setFill(userColors.get(userId));
        cursor.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");

        cursorBox.getChildren().addAll(usernameText, cursor);

        StackPane stack = new StackPane(cursorBox);
        stack.setStyle("-fx-background-color: rgba(255,255,255,0.7); -fx-padding: 2; -fx-background-radius: 3;");
        popup.getContent().add(stack);

        try {
            int safePosition = Math.min(position, editorTextArea.getText().length());

            String textUpToPosition = editorTextArea.getText().substring(0, safePosition);
            int lineBreaks = 0;
            int lastLineLength = 0;

            for (int i = 0; i < textUpToPosition.length(); i++) {
                if (textUpToPosition.charAt(i) == '\n') {
                    lineBreaks++;
                    lastLineLength = 0;
                } else {
                    lastLineLength++;
                }
            }

            Text tempText = new Text("X");
            tempText.setFont(editorTextArea.getFont());
            double charWidth = tempText.getBoundsInLocal().getWidth();
            double lineHeight = tempText.getBoundsInLocal().getHeight() * 1.5;

            double paddingLeft = editorTextArea.getPadding().getLeft();
            double x = (lastLineLength * charWidth) + paddingLeft;

            double paddingTop = editorTextArea.getPadding().getTop();
            double y = (lineBreaks * lineHeight) + paddingTop;

            Bounds bounds = editorTextArea.localToScreen(editorTextArea.getBoundsInLocal());
            if (bounds != null) {
                double offsetX = 0;
                double offsetY = 0;

                if (editorTextArea.getFont().getSize() > 14) {
                    offsetX = -1;
                    offsetY = 2;
                }

                popup.show(editorTextArea,
                        bounds.getMinX() + x + offsetX,
                        bounds.getMinY() + y + offsetY);
                remoteCursors.put(userId, popup);
            }
        } catch (Exception e) {
            System.out.println("Cursor popup failed: " + e.getMessage());
        }
    }

    private void copyToClipboard(String text) {
            // Get system clipboard
        javafx.scene.input.Clipboard clipboard = javafx.scene.input.Clipboard.getSystemClipboard();
            // Create a clipboard content container

        javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
            // Add the text to the clipboard content

        content.putString(text);
        clipboard.setContent(content);
    }

    private String getFileExtension(String filename) {
        if (filename == null || filename.isEmpty() || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf(".") + 1);
    }

    private void exportWithComments(File file) throws IOException {
        JsonObject exportData = new JsonObject();
        exportData.addProperty("text", editorTextArea.getText());

        JsonArray commentsArray = new JsonArray();
        Map<String, Comment> comments = commentManager.getComments();

        if (comments != null && !comments.isEmpty()) {
            for (Comment comment : comments.values()) {
                JsonObject commentObj = new JsonObject();
                commentObj.addProperty("userId", comment.getUserId());
                commentObj.addProperty("content", comment.getContent());

                JsonObject positionObj = new JsonObject();
                positionObj.addProperty("line", comment.getPosition().getLine());
                positionObj.addProperty("column", comment.getPosition().getColumn());
                commentObj.add("position", positionObj);

                commentsArray.add(commentObj);
            }
        }
        exportData.add("comments", commentsArray);

        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
            writer.write(exportData.toString());
        }

        System.out.println("Document exported to " + file.getAbsolutePath()
                + " with " + (comments != null ? comments.size() : 0) + " comments");
    }

    private ImageView loadIcon(String path, int size) {
        try {
            java.io.InputStream stream = getClass().getResourceAsStream(path);
            if (stream != null) {
                ImageView icon = new ImageView(new Image(stream));
                icon.setFitWidth(size);
                icon.setFitHeight(size);
                return icon;
            } else {
                System.err.println("Icon resource not found: " + path);
                Circle circle = new Circle(size / 2, Color.GRAY);
                StackPane pane = new StackPane(circle);
                pane.setPrefSize(size, size);

                ImageView fallback = new ImageView();
                fallback.setFitWidth(size);
                fallback.setFitHeight(size);
                return fallback;
            }
        } catch (Exception e) {
            System.err.println("Error loading icon: " + e.getMessage());
            ImageView fallback = new ImageView();
            fallback.setFitWidth(size);
            fallback.setFitHeight(size);
            return fallback;
        }
    }

    private HBox createUserRow(String username) {
        ImageView icon = loadIcon("/Icons/person.png", 16);
        Text usernameText = new Text(username);

        if (username.contains("(you)")) {
            usernameText.setStyle("-fx-font-weight: bold;");
        } else if (username.contains("(editor)")) {
            usernameText.setFill(Color.valueOf("#1E88E5"));
        } else {
            usernameText.setFill(Color.valueOf("#757575"));
        }

        return new HBox(5, icon, usernameText);
    }

    public void showServerError(String error) {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Error");
            alert.setHeaderText("Server Error");
            alert.setContentText(error);
            alert.showAndWait();
        });
    }

    private void showWarning(String header, String message) {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setTitle("Warning");
            alert.setHeaderText(header);
            alert.setContentText(message);
            alert.showAndWait();
        });
    }

    private boolean isAsciiString(String text) {
        if (text == null) {
            return true;
        }

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c > 127) {
                return false;
            }
        }

        return true;
    }

    private String sanitizeToAscii(String text) {
        if (text == null) {
            return "";
        }

        StringBuilder sanitized = new StringBuilder(text.length());

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c <= 127) {
                sanitized.append(c);
            }
        }

        return sanitized.toString();
    }

    private void updateActiveUsersCount(int count) {
        Platform.runLater(() -> {
            activeUsersCountLabel.setText("(" + count + ")");
        });
    }

    private void updateCommentsCount(int count) {
        Platform.runLater(() -> {
            commentsCountLabel.setText("(" + count + ")");
        });
    }

}
