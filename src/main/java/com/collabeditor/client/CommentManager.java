package com.collabeditor.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.collabeditor.common.Comment;
import com.collabeditor.common.CursorPosition;

public class CommentManager {
    private final Map<String, Comment> comments = new ConcurrentHashMap<>();

    public void addComment(Comment comment) {
        comments.put(comment.getUserId(), comment);
    }

    public void removeComment(String userId) {
        comments.remove(userId);
    }

    public Comment getComment(String userId) {
        return comments.get(userId);
    }

    public Map<String, Comment> getComments() {
        return comments;
    }

    public void clear() {
        comments.clear();
    }

    public boolean isPositionCommented(CursorPosition position) {
        for (Comment comment : comments.values()) {
            if (comment.getPosition().getLine() == position.getLine() &&
                    comment.getPosition().getColumn() == position.getColumn()) {
                return true;
            }
        }
        return false;
    }
}