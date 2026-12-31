package com.collabeditor.common;

import com.google.gson.JsonObject;

public class Comment {
    private final String userId;
    private final String content;
    private final CursorPosition position;

    public Comment(String userId, String content, CursorPosition position) {
        this.userId = userId;
        this.content = content;
        this.position = position;
    }

    public String getUserId() {
        return userId;
    }

    public String getContent() {
        return content;
    }

    public CursorPosition getPosition() {
        return position;
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("userId", userId);
        json.addProperty("content", content);
        JsonObject positionJson = new JsonObject();
        positionJson.addProperty("line", position.getLine());
        positionJson.addProperty("column", position.getColumn());
        json.add("position", positionJson);
        return json;
    }
}