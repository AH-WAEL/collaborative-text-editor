package com.collabeditor.common;

import com.collabeditor.crdt.CRDTOperation;
import com.google.gson.JsonObject;

public class Message {

    private final MessageType type;
    private final JsonObject data;

    public Message(MessageType type, JsonObject data) {
        this.type = type;
        this.data = data;
    }

    public static Message createErrorMessage(String message) {
        JsonObject data = new JsonObject();
        data.addProperty("message", message);
        return new Message(MessageType.ERROR, data);
    }

    public static Message createOperationMessage(CRDTOperation operation) {
        JsonObject data = new JsonObject();
        data.add("operation", operation.toJson());

        Message message = new Message(MessageType.OPERATION, data);
        System.out.println("Created operation message: " + message.toJson());
        return message;
    }

    public static Message createJoinSuccessMessage(String sessionId, boolean isEditor) {
        JsonObject data = new JsonObject();
        data.addProperty("sessionId", sessionId);
        data.addProperty("isEditor", isEditor);
        return new Message(MessageType.JOIN_SUCCESS, data);
    }

    public static Message createCursorUpdateMessage(JsonObject cursorData) {
        return new Message(MessageType.CURSOR_UPDATE, cursorData);
    }

    public static Message createCommentMessage(Comment comment) {
        JsonObject data = new JsonObject();
        data.addProperty("userId", comment.getUserId());
        data.addProperty("content", comment.getContent());
        data.add("position", comment.getPosition().toJson());
        return new Message(MessageType.COMMENT, data);
    }

    public static Message createRemoveCommentMessage(String commentUserId) {
        JsonObject data = new JsonObject();
        data.addProperty("userId", commentUserId);
        return new Message(MessageType.REMOVE_COMMENT, data);
    }

    public static Message createUserListMessage(JsonObject userListData) {
        return new Message(MessageType.USER_LIST, userListData);
    }

    public MessageType getType() {
        return type;
    }

    public JsonObject getData() {
        return data;
    }

    public String toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("type", type.name());
        json.add("data", data);
        return json.toString();
    }
}
