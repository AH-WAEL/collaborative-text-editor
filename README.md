# Collaborative text editor

A desktop text editor that several people can use on the same document at the same time. Built with Java, JavaFX and WebSockets.

Team project for the CMPS211 course at Cairo University, Spring 2025.

## What it does

- Up to four people edit at once and see each other's cursors.
- Edits are merged with a character-based CRDT (a data structure that lets everyone's changes combine without conflicts).
- Separate codes for editors and viewers.
- Comments, undo and redo, and opening or saving `.txt` files.
- If the connection drops, a user can rejoin within five minutes.

## Run it

You need Java 11 or later and Maven.

```bash
mvn package
java -cp target/collaborative-editor-1.0-SNAPSHOT.jar com.collabeditor.server.ServerMain
```

The server listens on port 8080. Then start one client per person, each in its own terminal:

```bash
mvn javafx:run
```

## Limits

Documents live in the server's memory, so they are lost when the server stops. There are no accounts, and traffic isn't encrypted.

## Team

Julia Emad, Adam El Masry, Ahmed Wael and Mohamed Ahmed Sayed.
