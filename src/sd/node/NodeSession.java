package sd.node;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.List;
import sd.common.NodeProtocol;

/** Handles one coordinator control connection to a LocalNode. */
final class NodeSession implements Runnable {
    private final Socket socket;
    private final NodeStore store;
    private AgentUpstream upstream;

    NodeSession(Socket socket, NodeStore store) {
        this.socket = socket;
        this.store = store;
    }

    @Override
    public void run() {
        try (Socket s = socket) {
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));

            while (true) {
                int op = in.readInt();
                switch (op) {
                    case NodeProtocol.RUN:
                        handleRun(NodeProtocol.Run.deserialize(in), out);
                        break;
                    case NodeProtocol.FETCH:
                        handleFetch(in, out);
                        break;
                    case NodeProtocol.DROP:
                        handleDrop(in, out);
                        break;
                    default:
                        throw new IOException("unknown local node operation: " + op);
                }
            }
        } catch (IOException ignored) {
            // coordinator closed the session
        } finally {
            if (upstream != null) {
                upstream.close();
            }
        }
    }

    private void handleRun(NodeProtocol.Run request, DataOutputStream out) throws IOException {
        store.begin(request.taskId());
        List<String> output;
        try {
            NodeProtocol.Input stageInput = request.input();
            List<String> input = stageInput.isRefs()
                    ? store.resolve(stageInput.refs())
                    : stageInput.strings();

            AgentUpstream up = upstream(request.agentHost(), request.agentPort());
            output = up.call(input);
        } catch (IOException e) {
            store.abort(request.taskId());
            NodeProtocol.writeError(out, e.getMessage());
            out.flush();
            return;
        }

        store.complete(request.taskId(), request.stageId(), output);
        NodeProtocol.writeOk(out);
        out.flush();
    }

    private void handleFetch(DataInputStream in, DataOutputStream out) throws IOException {
        long taskId = in.readLong();
        int stageId = in.readInt();
        try {
            List<String> value = store.get(taskId, stageId);
            NodeProtocol.writeOk(out);
            NodeProtocol.writeStrings(out, value);
        } catch (IOException e) {
            NodeProtocol.writeError(out, e.getMessage());
        }
        out.flush();
    }

    private void handleDrop(DataInputStream in, DataOutputStream out) throws IOException {
        store.drop(in.readLong());
        NodeProtocol.writeOk(out);
        out.flush();
    }

    private AgentUpstream upstream(String host, int port) throws IOException {
        if (upstream != null && upstream.matches(host, port)) {
            return upstream;
        }
        if (upstream != null) {
            upstream.close();
        }
        upstream = new AgentUpstream(host, port);
        return upstream;
    }
}
