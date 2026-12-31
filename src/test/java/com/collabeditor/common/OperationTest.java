package com.collabeditor.common;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public class OperationTest {

    @Test
    public void testOperationCreation() {
        CursorPosition position = new CursorPosition(1, 5);
        Operation operation = new Operation(OperationType.INSERT, "Hello", position, "user1");

        assertEquals(OperationType.INSERT, operation.getType());
        assertEquals("Hello", operation.getContent());
        assertEquals(position, operation.getPosition());
        assertEquals("user1", operation.getUserId());
    }

    @Test
    public void testOperationEquality() {
        CursorPosition position1 = new CursorPosition(1, 5);
        CursorPosition position2 = new CursorPosition(1, 5);

        Operation op1 = new Operation(OperationType.INSERT, "Hello", position1, "user1");
        Operation op2 = new Operation(OperationType.INSERT, "Hello", position2, "user1");

        assertEquals(op1.getType(), op2.getType());
        assertEquals(op1.getContent(), op2.getContent());
        assertEquals(op1.getPosition().getLine(), op2.getPosition().getLine());
        assertEquals(op1.getPosition().getColumn(), op2.getPosition().getColumn());
        assertEquals(op1.getUserId(), op2.getUserId());
    }
}