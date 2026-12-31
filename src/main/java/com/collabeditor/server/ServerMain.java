package com.collabeditor.server;

public class ServerMain {

    public static void main(String[] args) {
        WebSocketHandler server = new WebSocketHandler();
        server.start();
        System.out.println("WebSocket server started on port 8080");
    }
}
