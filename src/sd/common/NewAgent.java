package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class NewAgent implements Message {
    private final String type;
    private final String host;
    private final int port;
    private final int n;

    public NewAgent(String type, String host, int port, int n) {
        this.type = type;
        this.host = host;
        this.port = port;
        this.n = n;
    }

    public String type() { return type; }
    public String host() { return host; }
    public int port() { return port; }
    public int n() { return n; }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeUTF(type);
        out.writeUTF(host);
        out.writeInt(port);
        out.writeInt(n);
    }

    public static NewAgent deserialize(DataInputStream in) throws IOException {
        String type = in.readUTF();
        String host = in.readUTF();
        int port = in.readInt();
        int n = in.readInt();
        return new NewAgent(type, host, port, n);
    }
}
