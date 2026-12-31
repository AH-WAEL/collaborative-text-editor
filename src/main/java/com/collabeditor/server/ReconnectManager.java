package com.collabeditor.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.collabeditor.crdt.CRDTOperation;

public class ReconnectManager {

    public static final long RECONNECT_TIMEOUT = 5 * 60 * 1000; // 5 minutes in milliseconds

    private final Map<String, SessionState> sessionStates = new ConcurrentHashMap<>();
    private final Map<String, Long> lastSeen = new ConcurrentHashMap<>();

    private static class SessionState {

        private final List<CRDTOperation> operations = new ArrayList<>();
        private final Map<String, List<CRDTOperation>> pendingOperations = new HashMap<>();
    }

    public void updateLastSeen(String userId) {
        lastSeen.put(userId, System.currentTimeMillis());
    }

    public boolean canReconnect(String userId) {
        Long lastSeenTime = lastSeen.get(userId);
        if (lastSeenTime == null) {
            return false;
        }
        return System.currentTimeMillis() - lastSeenTime <= RECONNECT_TIMEOUT;
    }

    public void addOperation(String sessionId, CRDTOperation operation) {
        SessionState state = sessionStates.computeIfAbsent(sessionId, k -> new SessionState());
        state.operations.add(operation);
    }

    public void addPendingOperation(String sessionId, String userId, CRDTOperation operation) {
        SessionState state = sessionStates.computeIfAbsent(sessionId, k -> new SessionState());
        state.pendingOperations.computeIfAbsent(userId, k -> new ArrayList<>()).add(operation);
    }

    public List<CRDTOperation> getMissedOperations(String sessionId, String userId) {
        SessionState state = sessionStates.get(sessionId);
        if (state == null) {
            return new ArrayList<>();
        }

        List<CRDTOperation> missed = new ArrayList<>(state.operations);
        List<CRDTOperation> pending = state.pendingOperations.remove(userId);
        if (pending != null) {
            missed.addAll(pending);
        }
        return missed;
    }

    public void clearSession(String sessionId) {
        sessionStates.remove(sessionId);
    }

    public void clearUser(String userId) {
        lastSeen.remove(userId);
    }
}
