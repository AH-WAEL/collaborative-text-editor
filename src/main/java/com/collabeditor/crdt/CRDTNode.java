package com.collabeditor.crdt;

import java.util.ArrayList;
import java.util.List;

public class CRDTNode implements Comparable<CRDTNode> {

    private final String id;
    private final Character value;
    private final String parentId;
    private final double position;
    private boolean isDeleted;
    private final List<CRDTNode> children = new ArrayList<>();
    private final int lamportClock;
    private final String siteId;

    public CRDTNode(String id, Character value, String parentId, double position, int lamportClock, String siteId) {
        this.id = id;
        this.value = value;
        this.parentId = parentId;
        this.position = position;
        this.lamportClock = lamportClock;
        this.siteId = siteId;
    }

    public String getId() {
        return id;
    }

    public Character getValue() {
        return isDeleted ? null : value;
    }

    public String getParentId() {
        return parentId;
    }

    public double getPosition() {
        return position;
    }

    public int getLamportClock() {
        return lamportClock;
    }

    public String getSiteId() {
        return siteId;
    }

    public boolean isDeleted() {
        return isDeleted;
    }

    public List<CRDTNode> getChildren() {
        return children;
    }

    public void delete() {
        isDeleted = true;
    }

    public void delete(boolean value) {
        isDeleted = value;
    }

    public void setDeleted(boolean deleted) {
        this.isDeleted = deleted;
    }

    public void addChild(CRDTNode child) {
        children.add(child);
        children.sort(null);
    }

    @Override
    public int compareTo(CRDTNode other) {
        if (this.position != other.position) {
            return Double.compare(this.position, other.position);
        }
        if (this.lamportClock != other.lamportClock) {
            return Integer.compare(other.lamportClock, this.lamportClock); // Descending
        }
        return this.siteId.compareTo(other.siteId);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CRDTNode)) {
            return false;
        }
        return id.equals(((CRDTNode) o).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return String.format("%s (pos=%.2f, clock=%d, site=%s)%s",
                value, position, lamportClock, siteId,
                isDeleted ? " [DELETED]" : "");
    }
}
