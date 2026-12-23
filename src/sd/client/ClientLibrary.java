package sd.client;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

import sd.common.Message;
import sd.common.MessageType;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;

public class ClientLibrary implements AutoCloseable {

    private String host;
    private int port;
    private int nextTag = 1;
    private Socket socket;
    private final TaggedConnection conn;

    private final ReentrantLock tagLock = new ReentrantLock(true);

    public ClientLibrary(String host, int port) throws IOException {
        this.host = host;
        this.port = port;
        this.socket = new Socket(host, port);
        this.conn = new TaggedConnection(socket);
    }

    public void login(String name, String password) throws IOException {
        tagLock.lock();
        try {
            authRequest(MessageType.LOGIN, List.of(name, password));
        } finally {
            tagLock.unlock();
        }
    }

    public void register(String name, String password, String institution) throws IOException {
        tagLock.lock();
        try {
            authRequest(MessageType.REGISTO, List.of(name, password, institution));
        } finally {
            tagLock.unlock();
        }
    }

    /** Must be called with tagLock held. */
    private void authRequest(MessageType type, List<String> data) throws IOException {
        int tag = nextTag++;
        byte[] payload = Message.encodeStrings(data);
        conn.send(tag, type.code, payload);

        Frame reply = conn.receive();
        MessageType t = MessageType.fromCode(reply.type);

        if (t == null) {
            throw new IOException("unknown message type: " + reply.type);
        }

        switch (t) {
            case OK:
                return;
            case ERRO:
                String reason = Message.decodeText(reply.data);
                throw new IOException(reason);
            default:
                throw new IOException("unexpected response: " + t);
        }
    }

    public List<String> submit(List<String> input) throws IOException {
        tagLock.lock();
        try {
            int tag = nextTag++;
            byte[] payload = Message.encodeStrings(input);
            conn.send(tag, MessageType.SUBMETER.code, payload);

            Frame reply = conn.receive();
            MessageType t = MessageType.fromCode(reply.type);

            if (t == null) {
                throw new IOException("unknown message type: " + reply.type);
            }

            switch (t) {
                case RESULTADO:
                    return Message.decodeStrings(reply.data);
                case ERRO:
                    String reason = Message.decodeText(reply.data);
                    throw new IOException(reason);
                default:
                    throw new IOException("unexpected response: " + t);
            }
        } finally {
            tagLock.unlock();
        }
    }

    public int addAgent(String type, String agentHost, int agentPort, int n) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        out.writeUTF(type);
        out.writeUTF(agentHost);
        out.writeInt(agentPort);
        out.writeInt(n);
        out.flush();
        byte[] payload = bos.toByteArray();

        tagLock.lock();
        try {
            int tag = nextTag++;
            conn.send(tag, MessageType.ADD_AGENTE.code, payload);

            Frame reply = conn.receive();
            MessageType t = MessageType.fromCode(reply.type);

            if (t == null) {
                throw new IOException("unknown message type: " + reply.type);
            }

            switch (t) {
                case OK:
                    return Integer.parseInt(Message.decodeText(reply.data));
                case ERRO:
                    throw new IOException(Message.decodeText(reply.data));
                default:
                    throw new IOException("unexpected response: " + t);
            }
        } finally {
            tagLock.unlock();
        }
    }

    @Override
    public void close() throws IOException {
        conn.close();
    }
}
