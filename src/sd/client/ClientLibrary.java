package sd.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import sd.common.ClientStatus;
import sd.common.Graph;
import sd.common.Message;
import sd.common.MessageType;
import sd.common.SystemStatus;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;

public class ClientLibrary implements AutoCloseable {

    private int nextTag = 1;
    private final Demultiplexer demux;

    private final ReentrantLock tagLock = new ReentrantLock();

    public ClientLibrary(String host, int port) throws IOException {
        this(host, port, null);
    }

    public ClientLibrary(String host, int port, NotificationListener listener) throws IOException {
        this.demux = new Demultiplexer(new TaggedConnection(new Socket(host, port)), listener);
        this.demux.start();
    }

    public void login(String name, String password) throws IOException {
        request(MessageType.LOGIN, Message.encodeStrings(List.of(name, password)), MessageType.OK);
    }

    public void register(String name, String password, String institution) throws IOException {
        request(MessageType.REGISTO, Message.encodeStrings(List.of(name, password, institution)), MessageType.OK);
    }

    public List<String> submit(Graph graph, List<String> input) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        graph.writeTo(out);
        out.write(Message.encodeStrings(input));
        out.flush();

        Frame reply = request(MessageType.SUBMETER, bos.toByteArray(), MessageType.RESULTADO);
        return Message.decodeStrings(reply.data);
    }

    public List<String> submit(List<String> input) throws IOException {
        Graph graph = new Graph();
        graph.addNode(1, "A");
        return submit(graph, input);
    }

    public int addAgent(String type, String agentHost, int agentPort, int n) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        out.writeUTF(type);
        out.writeUTF(agentHost);
        out.writeInt(agentPort);
        out.writeInt(n);
        out.flush();

        Frame reply = request(MessageType.ADD_AGENTE, bos.toByteArray(), MessageType.OK);
        return Integer.parseInt(Message.decodeText(reply.data));
    }

    public void removeAgent(int id) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        out.writeInt(id);
        out.flush();

        request(MessageType.REMOVER_AGENTE, bos.toByteArray(), MessageType.OK);
    }

    public void newWindow (boolean isInstitution, String name) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        out.writeBoolean(isInstitution);
        out.writeUTF(name);
        out.flush();

        request(MessageType.NOVA_JANELA, bos.toByteArray(), MessageType.OK);
    }

    public ClientStatus getStatus() throws IOException {
        Frame reply = request(MessageType.ESTADO, new byte[0], MessageType.ESTADO_RESP);
        return ClientStatus.readFrom(new DataInputStream(new ByteArrayInputStream(reply.data)));
    }

    public SystemStatus getSystemStatus() throws IOException {
        Frame reply = request(MessageType.ESTADO_SISTEMA, new byte[0], MessageType.ESTADO_SISTEMA_RESP);
        return SystemStatus.readFrom(new DataInputStream(new ByteArrayInputStream(reply.data)));
    }

    /** Sends one request and waits, holding no lock, for the reply with the same tag. */
    private Frame request(MessageType type, byte[] payload, MessageType expected) throws IOException {
        int tag = newTag();
        demux.send(new Frame(tag, type.code, payload));

        Frame reply;
        try {
            reply = demux.receive(tag);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("interrupted while waiting for the reply");
        }

        if (reply.type == MessageType.ERRO.code) {
            throw new IOException(Message.decodeText(reply.data));
        }
        if (reply.type != expected.code) {
            throw new IOException("unexpected response type: " + reply.type);
        }
        return reply;
    }

    private int newTag() {
        tagLock.lock();
        try {
            return nextTag++;
        } finally {
            tagLock.unlock();
        }
    }

    @Override
    public void close() throws IOException {
        demux.close();
    }
}
