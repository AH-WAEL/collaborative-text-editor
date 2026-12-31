package com.collabeditor.common;

import com.google.gson.JsonObject;

public class CursorPosition {
    private int line;
    private int column;

    public CursorPosition(int line, int column) {
        this.line = line;
        this.column = column;
    }

    public int getLine() {
        return line;
    }

    public int getColumn() {
        return column;
    }

    public void setLine(int line) {
        this.line = line;
    }

    public void setColumn(int column) {
        this.column = column;
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("line", line);
        json.addProperty("column", column);
        return json;
    }
}