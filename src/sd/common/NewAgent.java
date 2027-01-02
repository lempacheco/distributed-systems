package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class NewAgent implements Message {
    private final String type;
    private final String host;
    private final int port;
    private final int n;
    private final String nodeHost;
    private final int nodePort;

    public NewAgent(String type, String host, int port, int n) {
        this(type, host, port, n, "", 0);
    }

    public NewAgent(String type, String host, int port, int n, String nodeHost, int nodePort) {
        this.type = type;
        this.host = host;
        this.port = port;
        this.n = n;
        this.nodeHost = nodeHost == null ? "" : nodeHost;
        this.nodePort = nodePort;
    }

    public String type() { return type; }
    public String host() { return host; }
    public int port() { return port; }
    public int n() { return n; }
    public String nodeHost() { return nodeHost; }
    public int nodePort() { return nodePort; }

    public boolean viaNode() {
        return !nodeHost.isBlank() || nodePort != 0;
    }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeUTF(type);
        out.writeUTF(host);
        out.writeInt(port);
        out.writeInt(n);
        out.writeUTF(nodeHost);
        out.writeInt(nodePort);
    }

    public static NewAgent deserialize(DataInputStream in) throws IOException {
        String type = in.readUTF();
        String host = in.readUTF();
        int port = in.readInt();
        int n = in.readInt();
        String nodeHost = in.readUTF();
        int nodePort = in.readInt();
        return new NewAgent(type, host, port, n, nodeHost, nodePort);
    }
}
