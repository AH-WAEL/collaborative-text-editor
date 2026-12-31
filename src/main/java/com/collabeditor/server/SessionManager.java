package com.collabeditor.server;

import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SessionManager {

    public static final int MAX_EDITORS = 4;

    public static class Session {

        private final String sessionId;
        private final String editorCode;
        private final String viewerCode;
        private final Set<UserInfo> activeUsers = ConcurrentHashMap.newKeySet();

        public Session(String sessionId, String editorCode, String viewerCode) {
            this.sessionId = sessionId;
            this.editorCode = editorCode;
            this.viewerCode = viewerCode;
        }

        public String getSessionId() {
            return sessionId;
        }

        public String getEditorCode() {
            return editorCode;
        }

        public String getViewerCode() {
            return viewerCode;
        }

        public Set<UserInfo> getActiveUsers() {
            return activeUsers;
        }

        public void addUser(UserInfo user) {
            activeUsers.add(user);
        }

        public void removeUser(UserInfo user) {
            activeUsers.remove(user);
        }

        public UserInfo getUserById(String userId) {
            return activeUsers.stream()
                    .filter(user -> user.getUserId().equals(userId))
                    .findFirst()
                    .orElse(null);
        }

        public int countEditors() {
            return (int) activeUsers.stream()
                    .filter(UserInfo::isEditor)
                    .count();
        }
    }

    public static class UserInfo {

        private final String userId;
        private final boolean isEditor;

        public UserInfo(String userId, boolean isEditor) {
            this.userId = userId;
            this.isEditor = isEditor;
        }

        public String getUserId() {
            return userId;
        }

        public boolean isEditor() {
            return isEditor;
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (obj == null || getClass() != obj.getClass()) {
                return false;
            }
            UserInfo other = (UserInfo) obj;
            return Objects.equals(userId, other.userId);
        }
    }

    private static final Map<String, Session> sessionsByEditorCode = new ConcurrentHashMap<>();
    private static final Map<String, Session> sessionsByViewerCode = new ConcurrentHashMap<>();
    private static final Map<String, Session> sessionsById = new ConcurrentHashMap<>();
    private static final Random random = new Random();

    public static Session createSession() {
        String sessionId = UUID.randomUUID().toString();
        String editorCode = generateUniqueCode();
        String viewerCode = generateUniqueCode();
        Session session = new Session(sessionId, editorCode, viewerCode);
        sessionsByEditorCode.put(editorCode, session);
        sessionsByViewerCode.put(viewerCode, session);
        sessionsById.put(sessionId, session);
        return session;
    }

    public static Session joinSession(String code) {
        Session session = sessionsByEditorCode.get(code);
        if (session != null) {
            return session;
        }
        return sessionsByViewerCode.get(code);
    }

    public static Session getSessionById(String sessionId) {
        return sessionsById.get(sessionId);
    }

    private static String generateUniqueCode() {
        String code;
        do {
            code = String.format("%06x", random.nextInt(0xFFFFFF));
        } while (sessionsByEditorCode.containsKey(code) || sessionsByViewerCode.containsKey(code));
        return code;
    }

    public static void removeUserFromSession(Session session, UserInfo user) {
        if (session != null) {
            session.removeUser(user);
            if (session.getActiveUsers().isEmpty()) {

                sessionsByEditorCode.remove(session.getEditorCode());
                sessionsByViewerCode.remove(session.getViewerCode());
                sessionsById.remove(session.getSessionId());
            }
        }
    }
}
