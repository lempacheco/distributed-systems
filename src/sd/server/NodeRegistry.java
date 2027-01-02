package sd.server;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import sd.common.NodeProtocol;

public class NodeRegistry {
    public static final class Node {
        private final int id;
        private final String host;
        private final int port;

        Node(int id, String host, int port) {
            this.id = id;
            this.host = host;
            this.port = port;
        }

        public int getId() { return id; }
        public String getHost() { return host; }
        public int getPort() { return port; }
    }

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, Node> byAddress = new HashMap<>();
    private final Map<Integer, Node> byId = new HashMap<>();
    private int nextId = 1;

    private static String address(String host, int port) {
        String h = host.trim().toLowerCase();
        if (h.equals("localhost")) {
            h = "127.0.0.1";
        }
        return h + ":" + port;
    }

    public Node getOrCreate(String host, int port) {
        String key = address(host, port);
        lock.lock();
        try {
            Node node = byAddress.get(key);
            if (node == null) {
                node = new Node(nextId++, host, port);
                byAddress.put(key, node);
                byId.put(node.getId(), node);
            }
            return node;
        } finally {
            lock.unlock();
        }
    }

    private Node get(int id) {
        lock.lock();
        try {
            return byId.get(id);
        } finally {
            lock.unlock();
        }
    }

    public List<String> fetch(int nodeId, List<NodeProtocol.Ref> refs) throws IOException {
        Node node = get(nodeId);
        if (node == null) {
            throw new IOException("unknown local node " + nodeId);
        }
        List<String> result = new ArrayList<>();
        for (NodeProtocol.Ref ref : refs) {
            result.addAll(fetchOne(node, ref));
        }
        return result;
    }

    public void drop(int nodeId, long taskId) {
        Node node = get(nodeId);
        if (node == null) {
            return;
        }
        try (Socket socket = new Socket(node.getHost(), node.getPort())) {
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

            out.writeInt(NodeProtocol.DROP);
            out.writeLong(taskId);
            out.flush();
            NodeProtocol.checkOk(in);
        } catch (IOException ignored) {
            // the node may be gone; nothing left to release
        }
    }

    private static List<String> fetchOne(Node node, NodeProtocol.Ref ref) throws IOException {
        try (Socket socket = new Socket(node.getHost(), node.getPort())) {
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

            out.writeInt(NodeProtocol.FETCH);
            out.writeLong(ref.taskId());
            out.writeInt(ref.stageId());
            out.flush();

            NodeProtocol.checkOk(in);
            return NodeProtocol.readStrings(in);
        }
    }
}
