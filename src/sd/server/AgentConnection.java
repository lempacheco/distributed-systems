package sd.server;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.List;

public class AgentConnection {
    private final String host;
    private final int port;

    private final Socket socket;
    private final DataInputStream in;    // reads the agent's reply
    private final DataOutputStream out;  // writes the request to the agent

    public AgentConnection(String host, int port) throws IOException {
        this.host = host;
        this.port = port;
        this.socket = new Socket(host, port);
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

    /**
     * Sends one RPC to the agent and waits for its reply.
     * Thread-safe: concurrent callers are served one at a time.
     */
    public List<String> call(List<String> input) throws IOException {
        // TODO
        throw new UnsupportedOperationException("call not implemented yet");
    }

}
