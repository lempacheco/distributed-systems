package sd.server;

import java.io.IOException;
import java.util.List;

import sd.common.Message;
import sd.common.MessageType;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;

public class ClientSession implements Runnable{
    private final TaggedConnection conn;
    private final ClientWriter writer;
    private final AgentConnection agent;
    private final Accounts accounts;

    private boolean authenticated = false;
    private String username;

    public ClientSession(TaggedConnection conn, ClientWriter writer, AgentConnection agent, Accounts accounts) {
        this.conn = conn;
        this.writer = writer;
        this.agent = agent;
        this.accounts = accounts;
    }

    @Override
    public void run() {
        try {
            while (true) {
                Frame f = conn.receive();  // blocks until a request arrives

                MessageType t = MessageType.fromCode(f.type);
                if (t == null) {
                    sendError(f.tag, "unknown message type: " + f.type);
                    continue;
                }

                if (!authenticated && !t.allowedBeforeLogin) {
                    sendError(f.tag, "authentication required");
                    continue;
                }

                if (authenticated && t == MessageType.REGISTO) {
                    sendError(f.tag, "already authenticated");
                    continue;
                }

                if (t.adminOnly && !accounts.isAdmin(username)) {
                    sendError(f.tag, "admin privileges required");
                    continue;
                }

                switch (t) {
                    case REGISTO:
                        handleRegister(f);
                        break;
                    case LOGIN:
                        handleLogin(f);
                        break;
                    case SUBMETER:
                        handleSubmit(f);
                        break;
                    default:
                        sendError(f.tag, "not implemented");
                        break;
                }
            }
        } catch (IOException e) {
            // EOF or socket closed: the client left
        } finally {
            writer.close();
        }
    }

    private void handleRegister(Frame f) {
        List<String> data;
        try {
            data = Message.decodeStrings(f.data);
        } catch (IOException e) {
            sendError(f.tag, "malformed REGISTO request");
            return;
        }

        if (data.size() != 3) {
            sendError(f.tag, "malformed REGISTO request");
            return;
        }

        String name = data.get(0);
        String password = data.get(1);
        String institution = data.get(2);

        if (name.isBlank() || password.isBlank() || institution.isBlank()) {
            sendError(f.tag, "name, password and institution must not be blank");
            return;
        }

        if (!accounts.register(name, password, institution)) {
            sendError(f.tag, "username already exists");
            return;
        }

        writer.enqueue(new Frame(f.tag, MessageType.OK.code, new byte[0]));
    }

    private void handleLogin(Frame f) {
        List<String> data;
        try {
            data = Message.decodeStrings(f.data);
        } catch (IOException e) {
            sendError(f.tag, "malformed LOGIN request");
            return;
        }

        if (data.size() != 2) {
            sendError(f.tag, "malformed LOGIN request");
            return;
        }

        String name = data.get(0);
        String password = data.get(1);

        if (!accounts.login(name, password)) {
            sendError(f.tag, "invalid credentials");
            return;
        }

        authenticated = true;
        username = name;
        writer.enqueue(new Frame(f.tag, MessageType.OK.code, new byte[0]));
    }

    private void handleSubmit(Frame f) {
        SubmitTask task = new SubmitTask(f, writer, agent);   // 1. the work to do
        Thread t = new Thread(task);                          // 2. create the thread
        t.start();
    }

    private void sendError(int tag, String reason) {
        writer.enqueue(new Frame(tag, MessageType.ERRO.code, Message.encodeText(reason)));
    }

}
