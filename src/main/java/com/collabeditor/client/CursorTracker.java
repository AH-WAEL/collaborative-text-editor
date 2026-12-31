package com.collabeditor.client;

import java.util.HashMap;
import java.util.Map;
import javafx.scene.paint.Color;

public class CursorTracker {
    private static final Color[] USER_COLORS = {
            Color.RED,
            Color.BLUE,
            Color.GREEN,
            Color.PURPLE
    };

    private final Map<String, CursorInfo> cursors = new HashMap<>();
    private int nextColorIndex = 0;

    public static class CursorInfo {
        private final double position;
        private final Color color;
        private final String userId;

        public CursorInfo(double position, Color color, String userId) {
            this.position = position;
            this.color = color;
            this.userId = userId;
        }

        public double getPosition() {
            return position;
        }

        public Color getColor() {
            return color;
        }

        public String getUserId() {
            return userId;
        }
    }

    public void updateCursor(String userId, double position) {
        if (!cursors.containsKey(userId)) {
            Color color = USER_COLORS[nextColorIndex % USER_COLORS.length];
            nextColorIndex++;
            cursors.put(userId, new CursorInfo(position, color, userId));
        } else {
            CursorInfo existing = cursors.get(userId);
            cursors.put(userId, new CursorInfo(position, existing.getColor(), userId));
        }
    }

    public void removeCursor(String userId) {
        cursors.remove(userId);
    }

    public Map<String, CursorInfo> getCursors() {
        return new HashMap<>(cursors);
    }

    public void clear() {
        cursors.clear();
        nextColorIndex = 0;
    }
}
