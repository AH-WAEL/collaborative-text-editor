package com.collabeditor.common;

public class User {
    private final String userId;
    private final String sessionId;
    private final boolean isEditor;

    public User(String userId, String sessionId, boolean isEditor) {
        this.userId = userId;
        this.sessionId = sessionId;
        this.isEditor = isEditor;
    }

    public String getUserId() {
        return userId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public boolean isEditor() {
        return isEditor;
    }

    @Override
    public String toString() {
        return userId + (isEditor ? " (editor)" : " (viewer)");
    }
}
