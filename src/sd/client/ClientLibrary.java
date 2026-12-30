package sd.client;

import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import sd.common.AgentId;
import sd.common.ClientStatus;
import sd.common.Empty;
import sd.common.Graph;
import sd.common.Login;
import sd.common.Message;
import sd.common.MessageType;
import sd.common.NewAgent;
import sd.common.NewWindow;
import sd.common.Registration;
import sd.common.StringList;
import sd.common.Submission;
import sd.common.SystemStatus;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;
import sd.common.Text;

public class ClientLibrary implements AutoCloseable {

    private static final int MAX_STRING_BYTES = 65535;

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
        checkLength(name);
        checkLength(password);
        request(MessageType.LOGIN, new Login(name, password), MessageType.OK);
    }

    public void register(String name, String password, String institution) throws IOException {
        checkLength(name);
        checkLength(password);
        checkLength(institution);
        request(MessageType.REGISTO, new Registration(name, password, institution), MessageType.OK);
    }

    public List<String> submit(Graph graph, List<String> input) throws IOException {
        Submission submission = new Submission(graph, input);
        for (int id : submission.graph().getNodes())
            checkLength(submission.graph().getType(id));
        for (String s : submission.input())
            checkLength(s);

        Frame reply = request(MessageType.SUBMETER, submission, MessageType.RESULTADO);
        return (StringList) reply.message;
    }

    public List<String> submit(List<String> input) throws IOException {
        Graph graph = new Graph();
        graph.addNode(1, "A");
        return submit(graph, input);
    }

    public int addAgent(String type, String agentHost, int agentPort, int n) throws IOException {
        checkLength(type);
        checkLength(agentHost);

        Frame reply = request(MessageType.ADD_AGENTE, new NewAgent(type, agentHost, agentPort, n), MessageType.AGENTE_ADICIONADO);
        return ((AgentId) reply.message).id();
    }

    public void removeAgent(int id) throws IOException {
        request(MessageType.REMOVER_AGENTE, new AgentId(id), MessageType.OK);
    }

    public void newWindow (boolean isInstitution, String name) throws IOException {
        checkLength(name);
        request(MessageType.NOVA_JANELA, new NewWindow(isInstitution, name), MessageType.OK);
    }

    public ClientStatus getStatus() throws IOException {
        Frame reply = request(MessageType.ESTADO, new Empty(), MessageType.ESTADO_RESP);
        return (ClientStatus) reply.message;
    }

    public SystemStatus getSystemStatus() throws IOException {
        Frame reply = request(MessageType.ESTADO_SISTEMA, new Empty(), MessageType.ESTADO_SISTEMA_RESP);
        return (SystemStatus) reply.message;
    }

    private Frame request(MessageType type, Message message, MessageType expected) throws IOException {
        int tag = newTag();
        demux.send(new Frame(tag, type, message));

        Frame reply;
        try {
            reply = demux.receive(tag);
        } catch (InterruptedException e) {
            throw new IOException("interrupted while waiting for the reply");
        }

        if (reply.type == MessageType.ERRO) {
            throw new IOException(((Text) reply.message).text());
        }
        if (reply.type != expected) {
            throw new IOException("unexpected response type: " + reply.type);
        }
        return reply;
    }

    private static void checkLength(String s) throws IOException {
        int bytes = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0001 && c <= 0x007F) bytes += 1;
            else if (c <= 0x07FF) bytes += 2;
            else bytes += 3;
        }
        if (bytes > MAX_STRING_BYTES) {
            throw new IOException("string too long: " + bytes + " bytes, maximum " + MAX_STRING_BYTES);
        }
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
