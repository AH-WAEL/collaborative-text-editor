package com.collabeditor.crdt;

import com.google.gson.JsonObject;

public class CRDTOperation {

    public enum OperationType {
        INSERT, DELETE
    }

    private final OperationType type;
    private final int position;
    private final String nodeId;
    private final String parentId;
    private final int lamportClock;
    private final Character character;
    private final String userId;

    public CRDTOperation(OperationType type, int position, String nodeId, String parentId, int lamportClock) {
        this(type, position, nodeId, parentId, lamportClock, null, null);
    }

    public CRDTOperation(OperationType type, int position, String nodeId, String parentId, int lamportClock,
            Character character) {
        this(type, position, nodeId, parentId, lamportClock, character, null);
    }

    public CRDTOperation(OperationType type, int position, String nodeId, String parentId, int lamportClock,
            Character character, String userId) {
        this.type = type;
        this.position = position;
        this.nodeId = nodeId;
        this.parentId = parentId;
        this.lamportClock = lamportClock;
        this.character = character;
        this.userId = userId;
    }

    public OperationType getType() {
        return type;
    }

    public int getPosition() {
        return position;
    }

    public String getNodeId() {
        return nodeId;
    }

    public String getParentId() {
        return parentId;
    }

    public int getLamportClock() {
        return lamportClock;
    }

    public Character getCharacter() {
        return character;
    }

    public String getUserId() {
        return userId;
    }

    @Override
    public String toString() {
        return String.format("%s {id=%s, val=%s, parent=%s, pos=%d, clock=%d}",
                type, nodeId, character, parentId, position, lamportClock);
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("type", type.toString());
        json.addProperty("id", nodeId);
        json.addProperty("value", character != null ? character.toString() : null);
        json.addProperty("parentId", parentId);
        json.addProperty("position", position);
        json.addProperty("lamportClock", lamportClock);
        if (userId != null) {
            json.addProperty("userId", userId);
        }
        return json;
    }
}
