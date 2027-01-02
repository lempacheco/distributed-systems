package sd.server;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import sd.common.NodeProtocol;

public class AgentConnection {
    private final boolean viaNode;
    private final int nodeId;
    private final String host;
    private final int port;

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final ReentrantLock lock = new ReentrantLock();

    private final ReentrantLock timeLock = new ReentrantLock();
    private boolean busy = false;
    private boolean expired = false;
    private int seconds = 0;

    public AgentConnection(String host, int port) throws IOException {
        this.viaNode = false;
        this.nodeId = -1;
        this.host = host;
        this.port = port;
        this.socket = new Socket(host, port);
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

	    public AgentConnection(NodeRegistry.Node node, String host, int port) throws IOException {
        this.viaNode = true;
        this.nodeId = node.getId();
        this.host = host;
        this.port = port;
        this.socket = new Socket(node.getHost(), node.getPort());
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

    public StageResult call(long taskId, int stageId, NodeProtocol.Input input) throws IOException {
        if (!viaNode && input.isRefs()) {
            throw new IOException("direct agent connection requires inline input");
        }

        this.lock.lock();
        try {
            begin();

            if (viaNode) {
                out.writeInt(NodeProtocol.RUN);
                new NodeProtocol.Run(agentHost, agentPort, taskId, stageId, input).serialize(out);
                out.flush();
                NodeProtocol.checkOk(in);
                if (!end()) throw new IOException("local node took too long to reply");
                return StageResult.ref(nodeId, taskId, stageId);
            }

            List<String> strings = input.strings();
            out.writeInt(strings.size());
            for (String s : strings) {
                out.writeUTF(s);
            }
            out.flush();

            int n = in.readInt();
            List<String> result = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                result.add(in.readUTF());
            }

            if (!end()) throw new IOException("agent took too long to reply");
            return StageResult.inline(result);
        } finally {
            this.lock.unlock();
        }
    }

    private void begin() {
        this.timeLock.lock();
        try {
            this.busy = true;
            this.seconds = 0;
        } finally {
            this.timeLock.unlock();
        }
    }

    private boolean end() {
        this.timeLock.lock();
        try {
            this.busy = false;
            return !this.expired;
        } finally {
            this.timeLock.unlock();
        }
    }

    public void tick(int maxSeconds) {
        this.timeLock.lock();
        try {
            if (!this.busy || this.expired) return;
            if (++this.seconds > maxSeconds) {
                this.expired = true;
                close();
            }
        } finally {
            this.timeLock.unlock();
        }
    }

    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {}
    }
}
