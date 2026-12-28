package sd.server;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import sd.common.ClientStatus;
import sd.common.Graph;
import sd.common.Message;
import sd.common.MessageType;
import sd.common.SystemStatus;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;

public class ClientSession implements Runnable{
    private final TaggedConnection conn; 
    private final ClientWriter writer; 
    private final AgentRegistry registry;
    private final Scheduler scheduler;
    private final TokenManager tokenManager;
    private final Accounts accounts;
    private final GraphValidator validator;
    private final ActiveTasks activeTasks = new ActiveTasks();


    private boolean authenticated = false;
    private String username;
    private String institution;

    public ClientSession(TaggedConnection conn, ClientWriter writer, AgentRegistry registry, Scheduler scheduler, TokenManager tokenManager, Accounts accounts, GraphValidator validator) {
        this.conn = conn;
        this.writer = writer;
        this.registry = registry;
        this.scheduler = scheduler;
        this.tokenManager = tokenManager;
        this.accounts = accounts;
        this.validator = validator;
    }

    @Override
    public void run() {
        try {
            while (true) {
                writer.awaitRoom();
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
                    case ADD_AGENTE:
                        handleNewAgent(f);
                        break;
                    case REMOVER_AGENTE:
                        handleRemoveAgent(f);
                        break;
                    case NOVA_JANELA:
                        handleNewWindow(f);
                        break;
                    case ESTADO:
                        handleStatus(f);
                        break;
                    case ESTADO_SISTEMA:
                        handleSystemStatus(f);
                        break;
                    default:
                        sendError(f.tag, "not implemented");
                        break;
                }
            }
        } catch (IOException | InterruptedException e) {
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
        institution = accounts.getInstitutionOf(name);
        writer.enqueue(new Frame(f.tag, MessageType.OK.code, new byte[0]));
    }

    private void handleSubmit(Frame f) {
        Graph graph;
        List<String> input;

        try {
            DataInputStream data = new DataInputStream(new ByteArrayInputStream(f.data)); 
            graph = Graph.readFrom(data); 
            input = Message.decodeStrings(data.readAllBytes());
            validator.validate(graph); 
        } catch (IOException e) {
            sendError(f.tag, "malformed SUBMETER request");
            return;
        } catch (IllegalArgumentException e) {
            sendError(f.tag, "invalid graph: " + e.getMessage());
            return;
        }

        Map<Integer, Stage> stages = new HashMap<>();
        for(int id: graph.getNodes()) {
            stages.put(id, new Stage(String.valueOf(id), graph.getType(id)));
        }

        for(int id: graph.getNodes()) {
            Stage stage = stages.get(id); 
            for(int next : graph.getSuccessors(id))
                stage.addStage(stages.get(next)); 
        }

        Stage entry = stages.get(graph.getEntries().get(0));
        Stage exit = stages.get(graph.getExits().get(0));
        Task task = new Task(f.tag, writer, exit, username, institution, tokenManager, stages.size(), activeTasks);
        // before start(): the task may finish right away
        if (!activeTasks.add(f.tag, task)) {
            sendError(f.tag, "too many tasks in progress");
            return;
        }
        task.start(entry, input);
    }

    private void handleNewAgent(Frame f) {
        DataInputStream data;
        ByteArrayInputStream byteData = new ByteArrayInputStream(f.data);
        data = new DataInputStream(byteData);

        String type, host;
        int port, N;

        //readUTF
        try {
            type = data.readUTF();
            host = data.readUTF();
            port = data.readInt();
            N = data.readInt();
        } catch (IOException e) {
            sendError(f.tag, "Incorrect read");
            return;
        }

        if (type.isBlank()) {sendError(f.tag, "Invalid type"); return;}
        if (host.isBlank()) {sendError(f.tag, "Invalid host"); return;}
        if (port < 1 || port > 65535) {sendError(f.tag, "Invalid port"); return;}
        if (N < 1) {sendError(f.tag, "Invalid N"); return;}

        ArrayList<AgentConnection> conns = new ArrayList<>();
        try {
            for (int i = 0; i < N; i++) {
                conns.add(new AgentConnection(host, port));
            }
        } catch (IOException e) {
            for (AgentConnection c : conns) {
                c.close();
            }
            sendError(f.tag, "Cannot connect to agent at " + host + ":" + port);
            return;
        }

        scheduler.addWorkers(type, N);
        int id = registry.registAgent(type, host, port, N);
        Agent agent = registry.getAgent(id);
        for (AgentConnection c : conns) {
            new Thread(new AgentWorker(agent, c, scheduler, registry)).start();
        }
        writer.enqueue(new Frame(f.tag, MessageType.OK.code, Message.encodeText(String.valueOf(id))));
    }

    private void handleRemoveAgent(Frame f) {
        DataInputStream data = new DataInputStream(new ByteArrayInputStream(f.data));
        int id;
        try {
            id = data.readInt();
        } catch (IOException e) {
            sendError(f.tag, "malformed REMOVER_AGENTE request");
            return;
        }

        Agent agent = registry.getAgent(id);
        if (agent == null) {
            sendError(f.tag, "agent " + id + " not found");
            return;
        }

        if (!scheduler.markRemoving(agent, writer, f.tag)) {
            sendError(f.tag, "agent " + id + " is already being removed");
        }
        // no OK here: the last worker of the agent answers when its RPC ends
    }

    private void handleStatus(Frame f) throws IOException {
        List<ClientStatus.TaskInfo> tasks = new ArrayList<>();
        for (Task t : activeTasks.snapshot()) {
            tasks.add(t.getInfo());
        }

        ClientStatus status = new ClientStatus(
                tokenManager.getUserUsage(username), tokenManager.getLimitUser(),
                tokenManager.getInstitutionUsage(institution), tokenManager.getLimitInstitution(),
                tasks);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        status.writeTo(new DataOutputStream(bos));
        writer.enqueue(new Frame(f.tag, MessageType.ESTADO_RESP.code, bos.toByteArray()));
    }

    private void handleSystemStatus(Frame f) throws IOException {
        List<SystemStatus.AgentInfo> agents = new ArrayList<>();
        for (Agent a : registry.getAgents()) {
            agents.add(a.getInfo());
        }

        SystemStatus status = new SystemStatus(agents, scheduler.queueSizes());

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        status.writeTo(new DataOutputStream(bos));
        writer.enqueue(new Frame(f.tag, MessageType.ESTADO_SISTEMA_RESP.code, bos.toByteArray()));
    }

    private void sendError(int tag, String reason) {
        writer.enqueue(new Frame(tag, MessageType.ERRO.code, Message.encodeText(reason)));
    }

    private void handleNewWindow(Frame f) {
        DataInputStream data;
        ByteArrayInputStream byteData = new ByteArrayInputStream(f.data);
        data = new DataInputStream(byteData);

        boolean isInstitution;
        String name;

        try {
            isInstitution = data.readBoolean();
            name = data.readUTF();
        } catch (IOException e) {
            sendError(f.tag, "malformed NOVA_JANELA request");
            return;
        }

        if (name.isBlank()) {sendError(f.tag, "Name is blank"); return;}
        if (isInstitution) this.tokenManager.resetInstitution(name);
        else this.tokenManager.resetUser(name);
        this.writer.enqueue(new Frame(f.tag, MessageType.OK.code, new byte[0]));
    }

}
