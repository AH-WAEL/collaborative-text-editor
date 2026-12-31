package com.collabeditor.utils;

import java.util.UUID;

public class IDGenerator {
    public static String generateNodeId() {
        return "node-" + UUID.randomUUID().toString();
    }

    public static String generateUserId() {
        return "user-" + UUID.randomUUID().toString();
    }

    public static String generateSessionId() {
        return "session-" + UUID.randomUUID().toString();
    }
}
