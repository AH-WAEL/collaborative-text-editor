package com.collabeditor.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.collabeditor.common.Comment;
import com.collabeditor.crdt.CRDTOperation;

public class UndoRedoManager {

    private static final int DEFAULT_MAX_HISTORY = 100;

    private final Deque<List<CRDTOperation>> undoStack = new ArrayDeque<>();
    private final Deque<List<CRDTOperation>> redoStack = new ArrayDeque<>();

    private final Deque<Map<String, Comment>> undoCommentStack = new ArrayDeque<>();
    private final Deque<Map<String, Comment>> redoCommentStack = new ArrayDeque<>();

    private final int maxHistory;
    private String userId;

    private List<CRDTOperation> currentGroup = new ArrayList<>();
    private Map<String, Comment> currentCommentGroup = new HashMap<>();
    private boolean isGrouping = false;

    public UndoRedoManager() {
        this(DEFAULT_MAX_HISTORY);
    }

    public UndoRedoManager(int maxHistory) {
        this(maxHistory, null);
    }

    public UndoRedoManager(int maxHistory, String userId) {
        this.maxHistory = maxHistory;
        this.userId = userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public void startOperationGroup() {
        isGrouping = true;
        currentGroup = new ArrayList<>();
        currentCommentGroup = new HashMap<>();
    }

    public void endOperationGroup() {
        if (isGrouping && !currentGroup.isEmpty()) {
            undoStack.push(new ArrayList<>(currentGroup));
            undoCommentStack.push(new HashMap<>(currentCommentGroup));

            currentGroup.clear();
            currentCommentGroup.clear();

            redoStack.clear();
            redoCommentStack.clear();

            while (undoStack.size() > maxHistory) {
                undoStack.removeLast();
                undoCommentStack.removeLast();
            }
        }
        isGrouping = false;
    }

    public void addComment(String commentId, Comment comment) {
        if (isGrouping) {
            currentCommentGroup.put(commentId, comment);
        } else {
            Map<String, Comment> singleCommentGroup = new HashMap<>();
            singleCommentGroup.put(commentId, comment);

            undoCommentStack.push(singleCommentGroup);

            while (undoCommentStack.size() > undoStack.size()) {
                undoCommentStack.removeLast();
            }
        }
    }

    public void addOperation(CRDTOperation operation) {
        if (userId != null && operation.getUserId() != null && !userId.equals(operation.getUserId())) {
            return;
        }

        if (isGrouping) {
            currentGroup.add(operation);
        } else {
            List<CRDTOperation> singleOpGroup = new ArrayList<>();
            singleOpGroup.add(operation);
            undoStack.push(singleOpGroup);
            redoStack.clear();

            while (undoStack.size() > maxHistory) {
                undoStack.removeLast();
            }
        }
    }

    public List<CRDTOperation> undo() {
        if (!undoStack.isEmpty()) {
            List<CRDTOperation> operations = undoStack.pop();
            Map<String, Comment> comments = undoCommentStack.isEmpty() ? new HashMap<>() : undoCommentStack.pop();

            if (operations == null || operations.isEmpty()) {
                System.err.println("Warning: Empty operation group in undo stack");
                return null;
            }

            redoStack.push(new ArrayList<>(operations));
            redoCommentStack.push(new HashMap<>(comments));

            List<CRDTOperation> reversedOps = new ArrayList<>(operations);
            java.util.Collections.reverse(reversedOps);

            System.out.println("Undoing " + reversedOps.size() + " operations with " + comments.size() + " comments");
            return reversedOps;
        }
        return null;
    }

    public Map<String, Comment> getUndoneComments() {
        if (!redoCommentStack.isEmpty()) {
            return new HashMap<>(redoCommentStack.peek());
        }
        return new HashMap<>();
    }

    public List<CRDTOperation> redo() {
        if (!redoStack.isEmpty()) {
            List<CRDTOperation> operations = redoStack.pop();
            Map<String, Comment> comments = redoCommentStack.isEmpty() ? new HashMap<>() : redoCommentStack.pop();

            if (operations == null || operations.isEmpty()) {
                System.err.println("Warning: Empty operation group in redo stack");
                return null;
            }

            undoStack.push(new ArrayList<>(operations));
            undoCommentStack.push(new HashMap<>(comments));

            System.out.println("Redoing " + operations.size() + " operations with " + comments.size() + " comments");
            return new ArrayList<>(operations);
        }
        return null;
    }

    public Map<String, Comment> getRedoneComments() {
        if (!undoCommentStack.isEmpty()) {
            return new HashMap<>(undoCommentStack.peek());
        }
        return new HashMap<>();
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
        undoCommentStack.clear();
        redoCommentStack.clear();
        currentGroup.clear();
        currentCommentGroup.clear();
        isGrouping = false;
    }
}
