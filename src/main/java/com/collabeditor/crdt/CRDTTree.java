package com.collabeditor.crdt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public class CRDTTree {

    private final Map<String, Node> nodes = new HashMap<>();
    private final Node root;

    private static class Node {

        String id;
        Character value;
        String parentId;
        List<String> children;

        Node(String id, Character value, String parentId) {
            this.id = id;
            this.value = value;
            this.parentId = parentId;
            this.children = new ArrayList<>();
        }
    }

    public CRDTTree() {
        root = new Node("root", null, null);
        nodes.put(root.id, root);
    }

    public void insert(int position, Character value, String nodeId, String parentId) {
        Node parent = nodes.get(parentId);
        if (parent == null) {
            parent = root;
        }

        Node newNode = new Node(nodeId, value, parent.id);
        nodes.put(nodeId, newNode);

        if (position >= parent.children.size()) {
            parent.children.add(nodeId);
        } else {
            parent.children.add(position, nodeId);
        }
    }

    public void delete(String nodeId) {
        Node node = nodes.get(nodeId);
        if (node != null) {
            Node parent = nodes.get(node.parentId);
            if (parent != null) {
                parent.children.remove(nodeId);
            }
            nodes.remove(nodeId);
        }
    }

    public String getNodeIdAt(int position) {
        List<String> inOrder = getInOrderTraversal();
        if (position >= 0 && position < inOrder.size()) {
            return inOrder.get(position);
        }
        return null;
    }

    private List<String> getInOrderTraversal() {
        List<String> result = new ArrayList<>();
        inOrderTraversal(root, result);
        return result;
    }

    private void inOrderTraversal(Node node, List<String> result) {
        if (node == null) {
            return;
        }
        for (String childId : node.children) {
            Node child = nodes.get(childId);
            if (child != null) {
                inOrderTraversal(child, result);
                if (child.value != null) {
                    result.add(child.id);
                }
            }
        }
    }

    @Override
    public String toString() {
        return buildVisibleText();
    }

    public String buildVisibleText() {
        StringBuilder sb = new StringBuilder();
        buildTextRecursive(root, sb);
        return sb.toString();
    }

    public void applyOperation(CRDTOperation op) {
        switch (op.getType()) {
            case INSERT:
                insert(op.getPosition(), op.getCharacter(), op.getNodeId(), op.getParentId());
                break;
            case DELETE:
                delete(op.getNodeId());
                break;
        }
    }

    public String getDocumentText() {
        return toString();
    }

    public static String generateNodeId() {
        return UUID.randomUUID().toString();
    }

    public int findVisibleIndexById(String nodeId) {
        return findIndexRecursive(root, nodeId, new int[]{0});
    }

    private int findIndexRecursive(Node node, String targetId, int[] count) {
        if (!node.id.equals("root") && node.value != null) {
            if (node.id.equals(targetId)) {
                return count[0];
            }
            count[0]++;
        }

        for (String childId : node.children) {
            Node child = nodes.get(childId);
            if (child != null) {
                int result = findIndexRecursive(child, targetId, count);
                if (result != -1) {
                    return result;
                }
            }
        }
        return -1;
    }

    private void buildTextRecursive(Node node, StringBuilder sb) {
        for (String childId : node.children) {
            Node child = nodes.get(childId);
            if (child != null && child.value != null) {
                sb.append(child.value);
            }
            if (child != null) {
                buildTextRecursive(child, sb);
            }
        }
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        JsonArray nodesArray = new JsonArray();

        for (Map.Entry<String, Node> entry : nodes.entrySet()) {
            Node node = entry.getValue();
            JsonObject nodeJson = new JsonObject();
            nodeJson.addProperty("id", node.id);
            if (node.value != null) {
                nodeJson.addProperty("value", node.value.toString());
            }
            if (node.parentId != null) {
                nodeJson.addProperty("parentId", node.parentId);
            }

            JsonArray childrenArray = new JsonArray();
            for (String childId : node.children) {
                childrenArray.add(childId);
            }
            nodeJson.add("children", childrenArray);

            nodesArray.add(nodeJson);
        }

        json.add("nodes", nodesArray);
        return json;
    }

    public static CRDTTree fromJson(JsonObject json) {
        CRDTTree tree = new CRDTTree();

        // Clear the default root node and its children
        tree.nodes.clear();

        if (json.has("nodes")) {
            JsonArray nodesArray = json.getAsJsonArray("nodes");

            // First pass: create all nodes
            for (int i = 0; i < nodesArray.size(); i++) {
                JsonObject nodeJson = nodesArray.get(i).getAsJsonObject();
                String id = nodeJson.get("id").getAsString();

                Character value = null;
                if (nodeJson.has("value") && !nodeJson.get("value").isJsonNull()) {
                    String valueStr = nodeJson.get("value").getAsString();
                    if (valueStr != null && !valueStr.isEmpty()) {
                        value = valueStr.charAt(0);
                    }
                }

                String parentId = null;
                if (nodeJson.has("parentId") && !nodeJson.get("parentId").isJsonNull()) {
                    parentId = nodeJson.get("parentId").getAsString();
                }

                Node node = new Node(id, value, parentId);
                tree.nodes.put(id, node);
            }

            // Second pass: set up children relationships
            for (int i = 0; i < nodesArray.size(); i++) {
                JsonObject nodeJson = nodesArray.get(i).getAsJsonObject();
                String id = nodeJson.get("id").getAsString();

                if (nodeJson.has("children")) {
                    JsonArray childrenArray = nodeJson.getAsJsonArray("children");
                    Node node = tree.nodes.get(id);

                    if (node != null) {
                        for (int j = 0; j < childrenArray.size(); j++) {
                            String childId = childrenArray.get(j).getAsString();
                            node.children.add(childId);
                        }
                    }
                }
            }
        }

        // Ensure we have a root node
        if (!tree.nodes.containsKey("root")) {
            tree.nodes.put("root", new Node("root", null, null));
        }

        return tree;
    }
}
