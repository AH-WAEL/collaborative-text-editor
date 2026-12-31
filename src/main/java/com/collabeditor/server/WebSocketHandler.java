package com.collabeditor.server;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import com.collabeditor.common.Comment;
import com.collabeditor.common.Message;
import com.collabeditor.common.User;
import com.collabeditor.crdt.CRDTOperation;
import com.collabeditor.crdt.CRDTTree;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class WebSocketHandler extends WebSocketServer {

    private static final int PORT = 8080;
    private static final Gson gson = new Gson();

    private final Map<WebSocket, User> connectedUsers = new ConcurrentHashMap<>();
    private final Map<String, CRDTTree> documentTrees = new ConcurrentHashMap<>();
    private final Map<String, Set<Comment>> sessionComments = new ConcurrentHashMap<>();

    public WebSocketHandler() {
        super(new InetSocketAddress(PORT));
    }

    @Override
    public void onStart() {
        // System.out.println("WebSocket Server started on port " + PORT);
        setConnectionLostTimeout(0);
        setConnectionLostTimeout(100);
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        System.out.println("New WebSocket connection: " + conn.getRemoteSocketAddress());
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        System.out.println("WebSocket closed: " + conn.getRemoteSocketAddress());

        User user = connectedUsers.remove(conn);
        if (user != null) {
            String sessionId = user.getSessionId();
            String userId = user.getUserId();

            System.out.println("User " + userId + " disconnected from session " + sessionId);

            SessionManager.Session session = SessionManager.getSessionById(sessionId);
            if (session != null) {
                SessionManager.removeUserFromSession(session,
                        new SessionManager.UserInfo(userId, false));

                broadcastUserList(session);
            }
        }
    }

    @Override
    public void onError(WebSocket conn, Exception ex) {
        ex.printStackTrace();
        if (conn != null) {
            connectedUsers.remove(conn);
        }
    }

    @Override
    public void onMessage(WebSocket conn, String message) {
        System.out.println("Received: " + message);
        try {
            JsonObject jsonObj = JsonParser.parseString(message).getAsJsonObject();
            String typeStr = jsonObj.get("type").getAsString();

            if (typeStr.equals("OPERATION") && jsonObj.has("operation")) {
                handleDirectOperation(conn, jsonObj);
                return;
            }

            if (typeStr.equals("cursor_update") && jsonObj.has("position")) {
                handleDirectCursorUpdate(conn, jsonObj);
                return;
            }

            Message msg = gson.fromJson(message, Message.class);
            if (msg == null || msg.getType() == null) {
                return;
            }

            switch (msg.getType()) {
                case JOIN:
                    handleJoin(conn, msg);
                    break;
                case CREATE_SESSION:
                    handleCreateSession(conn, msg);
                    break;
                case OPERATION:
                    handleOperation(conn, msg);
                    break;
                case CURSOR_UPDATE:
                    handleCursorUpdate(conn, msg);
                    break;
                case COMMENT:
                    handleComment(conn, msg);
                    break;

                case REMOVE_COMMENT:
                    handleRemoveComment(conn, msg);
                    break;
                default:
                    System.out.println("Unknown message type: " + msg.getType());
            }
        } catch (Exception e) {
            e.printStackTrace();
            conn.send(Message.createErrorMessage("Malformed message.").toJson());
        }
    }

    private void handleDirectOperation(WebSocket conn, JsonObject json) {
        User user = connectedUsers.get(conn);
        if (user == null) {
            System.out.println("Operation received from unknown user");
            return;
        }

        SessionManager.Session session = SessionManager.getSessionById(user.getSessionId());
        if (session == null) {
            System.out.println("Operation for unknown session: " + user.getSessionId());
            return;
        }

        try {
            JsonObject opJson = json.getAsJsonObject("operation");

            System.out.println("Operation JSON: " + opJson);

            CRDTOperation op = new CRDTOperation(
                    CRDTOperation.OperationType.valueOf(opJson.get("type").getAsString()),
                    opJson.get("position").getAsInt(),
                    opJson.get("id").getAsString(),
                    opJson.get("parentId").getAsString(),
                    opJson.get("lamportClock").getAsInt(),
                    opJson.has("value") && !opJson.get("value").isJsonNull()
                    ? opJson.get("value").getAsString().charAt(0) : null,
                    opJson.has("userId") ? opJson.get("userId").getAsString() : null
            );

            System.out.println("Created operation: " + op);

            CRDTTree tree = documentTrees.get(session.getSessionId());
            if (tree == null) {
                System.out.println("No CRDT tree for session: " + session.getSessionId());
                return;
            }

            tree.applyOperation(op);
            System.out.println("Applied operation to server tree. Current text: '" + tree.toString() + "'");

            if (!opJson.has("userId") && user != null) {
                opJson.addProperty("userId", user.getUserId());
            }

            JsonObject directOpMsg = new JsonObject();
            directOpMsg.addProperty("type", "operation");
            directOpMsg.add("operation", opJson);
            String directOpMsgStr = directOpMsg.toString();

            int broadcastCount = 0;
            for (Map.Entry<WebSocket, User> entry : connectedUsers.entrySet()) {
                User targetUser = entry.getValue();
                WebSocket client = entry.getKey();

                if (targetUser.getSessionId().equals(session.getSessionId())
                        && client.isOpen() && client != conn) {
                    System.out.println("Sending operation to " + targetUser.getUserId()
                            + " (isEditor: " + targetUser.isEditor() + ")");
                    client.send(directOpMsgStr);
                    broadcastCount++;
                }
            }

            System.out.println("Operation broadcast to " + broadcastCount + " clients");

        } catch (Exception e) {
            System.out.println("Error handling direct operation: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void handleJoin(WebSocket conn, Message msg) {
        JsonObject data = msg.getData();
        if (data == null) {
            sendError(conn, "Missing join data");
            return;
        }

        if (!data.has("code") || !data.has("userId")) {
            sendError(conn, "Missing 'code' or 'userId' in join request");
            return;
        }

        String code = data.get("code").getAsString();
        String userId = data.get("userId").getAsString();

        SessionManager.Session session = SessionManager.joinSession(code);
        if (session == null) {
            sendError(conn, "Invalid session code");
            return;
        }

        boolean isEditor = code.equals(session.getEditorCode());

        if (isEditor && session.countEditors() >= SessionManager.MAX_EDITORS) {
            isEditor = false;
            sendError(conn, "Maximum number of editors (" + SessionManager.MAX_EDITORS + ") reached. You have been joined as a viewer.");
            System.out.println("Maximum editors reached for session " + session.getSessionId() + ". User " + userId + " downgraded to viewer.");
        }

        User user = new User(userId, session.getSessionId(), isEditor);
        connectedUsers.put(conn, user);
        session.addUser(new SessionManager.UserInfo(userId, isEditor));

        JsonObject response = new JsonObject();
        response.addProperty("type", "JOIN_SUCCESS");
        response.addProperty("sessionId", session.getSessionId());
        response.addProperty("editorCode", session.getEditorCode());
        response.addProperty("viewerCode", session.getViewerCode());
        response.addProperty("userId", userId);
        response.addProperty("isEditor", isEditor);

        CRDTTree tree = documentTrees.get(session.getSessionId());
        if (tree != null) {
            response.addProperty("content", tree.toString());

            JsonArray nodeIds = new JsonArray();
            String content = tree.toString();
            for (int i = 0; i < content.length(); i++) {
                String nodeId = tree.getNodeIdAt(i);
                if (nodeId != null) {
                    JsonObject posInfo = new JsonObject();
                    posInfo.addProperty("position", i);
                    posInfo.addProperty("nodeId", nodeId);
                    posInfo.addProperty("character", String.valueOf(content.charAt(i)));
                    nodeIds.add(posInfo);
                }
            }
            response.add("nodeIds", nodeIds);
            System.out.println("Sending " + nodeIds.size() + " node IDs to client");
        }

        conn.send(response.toString());

        Set<Comment> comments = sessionComments.get(session.getSessionId());
        if (comments != null && !comments.isEmpty()) {
            System.out.println("Sending " + comments.size() + " existing comments to new client: " + userId);
            for (Comment comment : comments) {
                conn.send(Message.createCommentMessage(comment).toJson());
            }
        }

        broadcastUserList(session);

        System.out.printf("%s joined session [%s] as %s%n", userId, session.getSessionId(),
                isEditor ? "editor" : "viewer");
    }

    private void handleCreateSession(WebSocket conn, Message msg) {
        JsonObject data = msg.getData();
        if (data == null) {
            return;
        }

        String userId = data.get("userId").getAsString();
        boolean isEditor = data.get("isEditor").getAsBoolean();

        if (isEditor && SessionManager.MAX_EDITORS < 1) {
            isEditor = false;
            sendError(conn, "Editing is currently disabled. You have been joined as a viewer.");
            System.out.println("Editing is disabled. User " + userId + " downgraded to viewer.");
        }

        SessionManager.Session session = SessionManager.createSession();

        CRDTTree tree = new CRDTTree();
        documentTrees.put(session.getSessionId(), tree);

        if (data.has("content")) {
            String content = data.get("content").getAsString();
            for (int i = 0; i < content.length(); i++) {
                String nodeId = "node_" + i + "_" + (int) content.charAt(i);
                tree.insert(i, content.charAt(i), nodeId, "root");
                System.out.println("Server initialized character '" + content.charAt(i) + "' at position " + i + " with nodeId: " + nodeId);
            }
            System.out.println("Server CRDT tree initialized with " + content.length() + " characters");
        }

        User user = new User(userId, session.getSessionId(), isEditor);
        connectedUsers.put(conn, user);
        SessionManager.UserInfo userInfo = new SessionManager.UserInfo(userId, isEditor);
        session.addUser(userInfo);

        System.out.println("Added user to session: " + userId + " (isEditor: " + isEditor + ")");

        JsonObject response = new JsonObject();
        response.addProperty("type", "SESSION_CREATED");
        response.addProperty("sessionId", session.getSessionId());
        response.addProperty("editorCode", session.getEditorCode());
        response.addProperty("viewerCode", session.getViewerCode());
        response.addProperty("userId", userId);

        if (data.has("content")) {
            response.addProperty("content", data.get("content").getAsString());
        }

        conn.send(response.toString());

        broadcastUserList(session);
        System.out.printf("Session created [%s] by %s%n", session.getSessionId(), userId);
    }

    private void handleOperation(WebSocket conn, Message msg) {
        User user = connectedUsers.get(conn);
        if (user == null) {
            System.out.println("Operation received from unknown user");
            return;
        }

        SessionManager.Session session = SessionManager.getSessionById(user.getSessionId());
        if (session == null) {
            System.out.println("Operation for unknown session: " + user.getSessionId());
            return;
        }

        if (!user.isEditor()) {
            System.out.println("Operation rejected: User " + user.getUserId() + " is not an editor");
            sendError(conn, "You do not have permission to edit this document. Please join as an editor.");
            return;
        }

        CRDTOperation op = null;
        try {
            op = gson.fromJson(msg.getData(), CRDTOperation.class);

            if (op == null || op.getNodeId() == null) {
                if (msg.getData().has("operation")) {
                    op = gson.fromJson(msg.getData().getAsJsonObject("operation"), CRDTOperation.class);
                }
            }
        } catch (Exception e) {
            System.out.println("Failed to parse operation data: " + e.getMessage());
            return;
        }

        if (op == null || op.getNodeId() == null) {
            System.out.println("Invalid operation data: " + msg.getData());
            return;
        }

        CRDTTree tree = documentTrees.get(session.getSessionId());
        if (tree == null) {
            System.out.println("No CRDT tree for session: " + session.getSessionId());
            return;
        }

        tree.applyOperation(op);

        broadcastOperation(session, op);
    }

    private void broadcastOperation(SessionManager.Session session, CRDTOperation op) {
        Message operationMessage = Message.createOperationMessage(op);
        String json = operationMessage.toJson();

        System.out.println("Broadcasting operation: " + op);
        System.out.println("JSON message: " + json);

        int broadcastCount = 0;
        for (Map.Entry<WebSocket, User> entry : connectedUsers.entrySet()) {
            User user = entry.getValue();
            WebSocket client = entry.getKey();

            if (user.getSessionId().equals(session.getSessionId()) && client.isOpen()) {
                System.out.println("Sending operation to " + user.getUserId() + " (isEditor: " + user.isEditor() + ")");
                client.send(json);
                broadcastCount++;
            }
        }

        System.out.println("Operation broadcast to " + broadcastCount + " clients");
    }

    private void handleDirectCursorUpdate(WebSocket conn, JsonObject json) {
        User user = connectedUsers.get(conn);
        if (user == null) {
            return;
        }

        SessionManager.Session session = SessionManager.getSessionById(user.getSessionId());
        if (session == null) {
            return;
        }

        try {
            int position = json.get("position").getAsInt();

            JsonObject message = new JsonObject();
            message.addProperty("type", "cursor_update");
            message.addProperty("userId", user.getUserId());
            message.addProperty("position", position);
            String messageStr = message.toString();

            for (Map.Entry<WebSocket, User> entry : connectedUsers.entrySet()) {
                if (entry.getValue().getSessionId().equals(session.getSessionId())
                        && !entry.getKey().equals(conn)) {
                    entry.getKey().send(messageStr);
                }
            }
        } catch (Exception e) {
            System.out.println("Error handling direct cursor update: " + e.getMessage());
        }
    }

    private void handleCursorUpdate(WebSocket conn, Message msg) {
        User user = connectedUsers.get(conn);
        if (user == null) {
            return;
        }

        SessionManager.Session session = SessionManager.getSessionById(user.getSessionId());
        if (session == null) {
            return;
        }

        JsonObject data = msg.getData();
        int position = data.get("position").getAsInt();

        JsonObject message = new JsonObject();
        message.addProperty("type", "cursor_update");
        message.addProperty("userId", user.getUserId());
        message.addProperty("position", position);

        for (Map.Entry<WebSocket, User> entry : connectedUsers.entrySet()) {
            if (entry.getValue().getSessionId().equals(session.getSessionId())
                    && !entry.getKey().equals(conn)) {
                entry.getKey().send(message.toString());
            }
        }
    }

    private void handleComment(WebSocket conn, Message msg) {
        User user = connectedUsers.get(conn);
        if (user == null) {
            return;
        }

        SessionManager.Session session = SessionManager.getSessionById(user.getSessionId());
        if (session == null) {
            return;
        }

        Comment comment = gson.fromJson(msg.getData(), Comment.class);
        if (comment == null) {
            return;
        }

        sessionComments.computeIfAbsent(session.getSessionId(), k -> ConcurrentHashMap.newKeySet()).add(comment);

        for (WebSocket socket : connectedUsers.keySet()) {
            User targetUser = connectedUsers.get(socket);
            if (targetUser != null && targetUser.getSessionId().equals(session.getSessionId())) {
                socket.send(Message.createCommentMessage(comment).toJson());
            }
        }
    }

    private void handleRemoveComment(WebSocket conn, Message msg) {
        User user = connectedUsers.get(conn);
        if (user == null) {
            return;
        }

        SessionManager.Session session = SessionManager.getSessionById(user.getSessionId());
        if (session == null) {
            return;
        }

        JsonObject data = msg.getData();
        if (data == null || !data.has("userId")) {
            return;
        }

        String commentUserId = data.get("userId").getAsString();
        System.out.println("Removing comment from user: " + commentUserId);

        Set<Comment> comments = sessionComments.get(session.getSessionId());
        if (comments != null) {
            comments.removeIf(c -> c.getUserId().equals(commentUserId));
        }

        Message removeMsg = Message.createRemoveCommentMessage(commentUserId);
        String removeMsgStr = removeMsg.toJson();

        for (WebSocket socket : connectedUsers.keySet()) {
            User targetUser = connectedUsers.get(socket);
            if (targetUser != null && targetUser.getSessionId().equals(session.getSessionId()) && socket != conn) {
                socket.send(removeMsgStr);
            }
        }
    }

    private void broadcastUserList(SessionManager.Session session) {
        JsonObject message = new JsonObject();
        message.addProperty("type", "active_users");
        JsonArray users = new JsonArray();

        if (session.getActiveUsers().isEmpty()) {
            System.out.println("Warning: No active users in session " + session.getSessionId());
        }

        for (SessionManager.UserInfo user : session.getActiveUsers()) {
            JsonObject userObj = new JsonObject();
            userObj.addProperty("userId", user.getUserId());
            userObj.addProperty("isEditor", user.isEditor());
            users.add(userObj);
            System.out.println("Adding user to active list: " + user.getUserId()
                    + " (isEditor: " + user.isEditor() + ")");
        }

        message.add("users", users);
        String messageStr = message.toString();
        System.out.println("Broadcasting user list: " + messageStr);

        for (Map.Entry<WebSocket, User> entry : connectedUsers.entrySet()) {
            if (entry.getValue().getSessionId().equals(session.getSessionId())) {
                entry.getKey().send(messageStr);
            }
        }
    }

    private void sendError(WebSocket conn, String message) {
        conn.send(Message.createErrorMessage(message).toJson());
    }
}
