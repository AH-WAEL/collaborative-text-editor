package com.collabeditor.client;

import java.net.URI;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import com.collabeditor.crdt.CRDTOperation;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javafx.application.Platform;

public class WebSocket extends WebSocketClient {

    private final EditorScreenController controller;
    private Runnable onConnectListener;

    public WebSocket(URI serverUri, EditorScreenController controller) {
        super(serverUri);
        this.controller = controller;
    }

    public void addConnectListener(Runnable listener) {
        this.onConnectListener = listener;
    }

    @Override
    public void onOpen(ServerHandshake handshakedata) {
        System.out.println("Connected to server.");

        String sessionCode = controller.getSessionCode();
        if (sessionCode != null && !sessionCode.isEmpty()) {
            String joinJson = String.format(
                    "{\"type\":\"JOIN\", \"code\":\"%s\", \"userId\":\"%s\"}",
                    sessionCode,
                    controller.getUserId()
            );
            send(joinJson);
        }

        if (onConnectListener != null) {
            onConnectListener.run();
        }
    }

    @Override
    public void onMessage(String message) {
        Platform.runLater(() -> {
            try {
                JsonObject json = JsonParser.parseString(message).getAsJsonObject();
                String type = json.get("type").getAsString().toLowerCase();

                switch (type) {
                    case "cursor_update" -> {
                        String userId = json.get("userId").getAsString();
                        int position = json.get("position").getAsInt();
                        controller.showRemoteCursor(userId, position);
                    }
                    case "session_created" -> {
                        System.out.println("Received SESSION_CREATED message: " + json);
                        controller.handleSessionCreated(json);
                    }
                    case "join_success", "JOIN_SUCCESS" -> {
                        System.out.println("Received JOIN_SUCCESS message: " + json);

                        if (!json.has("editorCode") || !json.has("viewerCode")) {
                            System.err.println("Join success response missing codes");
                            return;
                        }

                        controller.handleSessionCreated(json);
                    }
                    case "active_users" -> {
                        System.out.println("Received active_users message: " + json);
                        controller.handleActiveUsers(json);
                    }

                    case "operation", "OPERATION" -> {
                        try {
                            System.out.println("Received operation message: " + json);
                            if (json.has("data") && json.getAsJsonObject("data").has("operation")) {
                                JsonObject opJson = json.getAsJsonObject("data").getAsJsonObject("operation");
                                System.out.println("Extracting operation from data.operation: " + opJson);
                                CRDTOperation op = createOperationFromJson(opJson);
                                System.out.println("Created operation object: " + op);
                                controller.applyRemoteOperation(op);
                            } else if (json.has("operation")) {
                                JsonObject opJson = json.getAsJsonObject("operation");
                                System.out.println("Extracting operation from root.operation: " + opJson);
                                CRDTOperation op = createOperationFromJson(opJson);
                                System.out.println("Created operation object: " + op);
                                controller.applyRemoteOperation(op);
                            } else {
                                System.err.println("Operation message missing operation data");
                            }
                        } catch (Exception e) {
                            System.err.println("Failed to handle operation message: " + e.getMessage());
                            e.printStackTrace();
                        }
                    }
                    case "comment", "COMMENT" -> {
                        System.out.println("Received comment message: " + json);
                        if (json.has("data")) {
                            controller.handleComment(json.getAsJsonObject("data"));
                        } else {

                            controller.handleComment(json);
                        }
                    }
                    case "remove_comment", "REMOVE_COMMENT" -> {
                        System.out.println("Received remove comment message: " + json);
                        if (json.has("data") && json.getAsJsonObject("data").has("userId")) {
                            String commentUserId = json.getAsJsonObject("data").get("userId").getAsString();
                            controller.removeComment(commentUserId);
                        } else if (json.has("userId")) {
                            String commentUserId = json.get("userId").getAsString();
                            controller.removeComment(commentUserId);
                        }
                    }

                    case "error", "ERROR" -> {
                        String errorMsg = "Unknown error";

                        if (json.has("message")) {
                            errorMsg = json.get("message").getAsString();
                        } else if (json.has("data") && json.getAsJsonObject("data").has("message")) {
                            errorMsg = json.getAsJsonObject("data").get("message").getAsString();
                        }

                        System.err.println("Server error: " + errorMsg);
                        controller.showServerError(errorMsg);
                    }
                    default ->
                        System.out.println("Unhandled message type: " + type);
                }
            } catch (Exception e) {
                System.out.println("Error handling message: " + message);
                e.printStackTrace();

                if (message.contains("ERROR") || message.contains("error")) {
                    try {
                        JsonObject json = JsonParser.parseString(message).getAsJsonObject();
                        String errorMsg = "Unknown error";

                        if (json.has("message")) {
                            errorMsg = json.get("message").getAsString();
                        } else if (json.has("data") && json.getAsJsonObject("data").has("message")) {
                            errorMsg = json.getAsJsonObject("data").get("message").getAsString();
                        }

                        controller.showServerError(errorMsg);
                    } catch (Exception ex) {
                        controller.showServerError("Error processing server response: " + e.getMessage());
                    }
                } else {
                    controller.showServerError("Error processing message: " + e.getMessage());
                }
            }
        });
    }

    private String sessionId;

    @Override
    public void onClose(int code, String reason, boolean remote) {
        System.out.println("Disconnected: " + reason);
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    @Override
    public void onError(Exception ex) {
        System.out.println("WebSocket error: " + ex.getMessage());
    }

    private CRDTOperation createOperationFromJson(JsonObject json) {
        try {
            String typeStr = json.get("type").getAsString();
            CRDTOperation.OperationType type = CRDTOperation.OperationType.valueOf(typeStr);
            String nodeId = json.get("id").getAsString();
            String parentId = json.get("parentId").getAsString();
            int position = json.get("position").getAsInt();
            int lamportClock = json.get("lamportClock").getAsInt();

            Character character = null;
            if (json.has("value") && !json.get("value").isJsonNull()) {
                String value = json.get("value").getAsString();
                if (value != null && !value.isEmpty()) {
                    character = value.charAt(0);
                }
            }

            String userId = null;
            if (json.has("userId") && !json.get("userId").isJsonNull()) {
                userId = json.get("userId").getAsString();
            }

            return new CRDTOperation(type, position, nodeId, parentId, lamportClock, character, userId);
        } catch (Exception e) {
            System.err.println("Error parsing operation JSON: " + e.getMessage());
            throw e;
        }
    }

    public void sendOperation(CRDTOperation op) {
        JsonObject message = new JsonObject();
        message.addProperty("type", "OPERATION");

        message.add("operation", op.toJson());

        send(message.toString());
    }
}
