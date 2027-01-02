package sd.node;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/** Persistent connection from a LocalNode session to a real local agent. */
final class AgentUpstream implements AutoCloseable {
    private final String host;
    private final int port;
    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;

    AgentUpstream(String host, int port) throws IOException {
        this.host = host;
        this.port = port;
        this.socket = new Socket(host, port);
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

    boolean matches(String host, int port) {
        return this.host.equals(host) && this.port == port;
    }

    List<String> call(List<String> input) throws IOException {
        out.writeInt(input.size());
        for (String s : input) {
            out.writeUTF(s);
        }
        out.flush();

        int n = in.readInt();
        if (n < 0) throw new IOException("invalid reply size: " + n);
        List<String> result = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            result.add(in.readUTF());
        }
        return result;
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {}
    }
}
