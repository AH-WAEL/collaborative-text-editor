package com.collabeditor.common;

public class Operation {
    private OperationType type;
    private String content;
    private CursorPosition position;
    private String userId;

    public Operation(OperationType type, String content, CursorPosition position, String userId) {
        this.type = type;
        this.content = content;
        this.position = position;
        this.userId = userId;
    }

    public OperationType getType() {
        return type;
    }

    public String getContent() {
        return content;
    }

    public CursorPosition getPosition() {
        return position;
    }

    public String getUserId() {
        return userId;
    }
}