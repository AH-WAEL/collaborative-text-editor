package com.collabeditor.common;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public class CursorPositionTest {

    @Test
    public void testCursorPositionCreation() {
        CursorPosition position = new CursorPosition(1, 5);

        assertEquals(1, position.getLine());
        assertEquals(5, position.getColumn());
    }

    @Test
    public void testCursorPositionSetters() {
        CursorPosition position = new CursorPosition(1, 5);

        position.setLine(2);
        position.setColumn(10);

        assertEquals(2, position.getLine());
        assertEquals(10, position.getColumn());
    }

    @Test
    public void testCursorPositionEquality() {
        CursorPosition pos1 = new CursorPosition(1, 5);
        CursorPosition pos2 = new CursorPosition(1, 5);

        assertEquals(pos1.getLine(), pos2.getLine());
        assertEquals(pos1.getColumn(), pos2.getColumn());
    }
}