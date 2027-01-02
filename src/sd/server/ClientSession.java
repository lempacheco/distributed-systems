package sd.server;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import sd.common.AgentId;
import sd.common.ClientStatus;
import sd.common.Empty;
import sd.common.Graph;
import sd.common.Login;
import sd.common.MessageType;
import sd.common.NewAgent;
import sd.common.NewWindow;
import sd.common.Registration;
import sd.common.Submission;
import sd.common.SystemStatus;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;
import sd.common.Text;

public class ClientSession implements Runnable{
    private final TaggedConnection conn; 
    private final ClientWriter writer; 
    private final AgentRegistry registry;
    private final Scheduler scheduler;
    private final TokenManager tokenManager;
    private final Accounts accounts;
    private final GraphValidator validator;
    private final NodeRegistry nodeRegistry;
    private final ActiveTasks activeTasks = new ActiveTasks();


    private boolean authenticated = false;
    private String username;
    private String institution;

    public ClientSession(TaggedConnection conn, ClientWriter writer, AgentRegistry registry, Scheduler scheduler, TokenManager tokenManager, Accounts accounts, GraphValidator validator, NodeRegistry nodeRegistry) {
        this.conn = conn;
        this.writer = writer;
        this.registry = registry;
        this.scheduler = scheduler;
        this.tokenManager = tokenManager;
        this.accounts = accounts;
        this.validator = validator;
        this.nodeRegistry = nodeRegistry;
    }

    @Override
    public void run() {
        try {
            while (true) {
                writer.awaitRoom();
                Frame f = conn.receive();  // blocks until a request arrives

                MessageType t = f.type;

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
            for (Task t : activeTasks.snapshot()) {
                t.stageFailed("client disconnected");
            }
        }
    }

    private void handleRegister(Frame f) {
        Registration data = (Registration) f.message;
        String name = data.name();
        String password = data.password();
        String institution = data.institution();

        if (name.isBlank() || password.isBlank() || institution.isBlank()) {
            sendError(f.tag, "name, password and institution must not be blank");
            return;
        }

        if (!accounts.register(name, password, institution)) {
            sendError(f.tag, "username already exists");
            return;
        }

        writer.enqueue(new Frame(f.tag, MessageType.OK, new Empty()));
    }

    private void handleLogin(Frame f) {
        Login data = (Login) f.message;
        String name = data.name();
        String password = data.password();

        if (!accounts.login(name, password)) {
            sendError(f.tag, "invalid credentials");
            return;
        }

        authenticated = true;
        username = name;
        institution = accounts.getInstitutionOf(name);
        writer.enqueue(new Frame(f.tag, MessageType.OK, new Empty()));
    }

    private void handleSubmit(Frame f) {
        Submission data = (Submission) f.message;
        Graph graph = data.graph();

        try {
            validator.validate(graph, data.input());
        } catch (IllegalArgumentException e) {
            sendError(f.tag, "invalid graph: " + e.getMessage());
            return;
        }

        Map<Integer, Stage> stages = new HashMap<>();
        for(int id: graph.getNodes()) {
            stages.put(id, new Stage(id, graph.getType(id)));
        }

        for(int id: graph.getNodes()) {
            Stage stage = stages.get(id); 
            for(int next : graph.getSuccessors(id))
                stage.addStage(stages.get(next)); 
        }

        Stage entry = stages.get(graph.getEntries().get(0));
        Stage exit = stages.get(graph.getExits().get(0));
        Task task = new Task(f.tag, writer, exit, username, institution, tokenManager, stages.size(), activeTasks, nodeRegistry);
        // before start(): the task may finish right away
        if (!activeTasks.add(f.tag, task)) {
            sendError(f.tag, "too many tasks in progress");
            return;
        }
        task.start(entry, data.input());
    }

    private void handleNewAgent(Frame f) {
        NewAgent data = (NewAgent) f.message;
        String type = data.type();
        String host = data.host();
        int port = data.port();
        int N = data.n();
        String nodeHost = data.nodeHost();
        int nodePort = data.nodePort();

        if (type.isBlank()) {sendError(f.tag, "Invalid type"); return;}
        if (host.isBlank()) {sendError(f.tag, "Invalid host"); return;}
        if (port < 1 || port > 65535) {sendError(f.tag, "Invalid port"); return;}
        if (N < 1) {sendError(f.tag, "Invalid N"); return;}
        if (data.viaNode()) {
            if (nodeHost.isBlank()) {sendError(f.tag, "Invalid node host"); return;}
            if (nodePort < 1 || nodePort > 65535) {sendError(f.tag, "Invalid node port"); return;}
        }

        if (!registry.reserveAddress(host, port)) {
            sendError(f.tag, "agent at " + host + ":" + port + " is already registered");
            return;
        }

        new Thread(() -> connectAgent(f.tag, type, host, port, N, nodeHost, nodePort)).start();
    }

    private void connectAgent(int tag, String type, String host, int port, int N,
                              String nodeHost, int nodePort) {
        ArrayList<AgentConnection> conns = new ArrayList<>();
        NodeRegistry.Node node = null;
        int nodeId = -1;
        try {
            if (!nodeHost.isBlank() || nodePort != 0) {
                node = nodeRegistry.getOrCreate(nodeHost, nodePort);
                nodeId = node.getId();
                for (int i = 0; i < N; i++) {
                    conns.add(new AgentConnection(node, host, port));
                }
            } else {
                for (int i = 0; i < N; i++) {
                    conns.add(new AgentConnection(host, port));
                }
            }
        } catch (IOException e) {
            for (AgentConnection c : conns) {
                c.close();
            }
            registry.releaseAddress(host, port);
            if (node != null) {
                sendError(tag, "Cannot connect to local node at " + nodeHost + ":" + nodePort);
            } else {
                sendError(tag, "Cannot connect to agent at " + host + ":" + port);
            }
            return;
        }

        scheduler.addWorkers(type, N);
        int id = registry.registAgent(type, host, port, N, nodeId, conns);
        Agent agent = registry.getAgent(id);
        for (AgentConnection c : conns) {
            new Thread(new AgentWorker(agent, c, scheduler, registry)).start();
        }
        writer.enqueue(new Frame(tag, MessageType.AGENTE_ADICIONADO, new AgentId(id)));
    }

    private void handleRemoveAgent(Frame f) {
        int id = ((AgentId) f.message).id();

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

    private void handleStatus(Frame f) {
        List<ClientStatus.TaskInfo> tasks = new ArrayList<>();
        for (Task t : activeTasks.snapshot()) {
            tasks.add(t.getInfo());
        }

        ClientStatus status = new ClientStatus(
                tokenManager.getUserUsage(username), tokenManager.getLimitUser(),
                tokenManager.getInstitutionUsage(institution), tokenManager.getLimitInstitution(),
                tasks);
        writer.enqueue(new Frame(f.tag, MessageType.ESTADO_RESP, status));
    }

    private void handleSystemStatus(Frame f) {
        List<SystemStatus.AgentInfo> agents = new ArrayList<>();
        for (Agent a : registry.getAgents()) {
            agents.add(a.getInfo());
        }

        SystemStatus status = new SystemStatus(agents, scheduler.queueSizes());
        writer.enqueue(new Frame(f.tag, MessageType.ESTADO_SISTEMA_RESP, status));
    }

    private void sendError(int tag, String reason) {
        writer.enqueue(new Frame(tag, MessageType.ERRO, new Text(reason)));
    }

    private void handleNewWindow(Frame f) {
        NewWindow data = (NewWindow) f.message;
        String name = data.name();

        if (name.isBlank()) {sendError(f.tag, "Name is blank"); return;}
        if (data.isInstitution()) this.tokenManager.resetInstitution(name);
        else this.tokenManager.resetUser(name);
        this.writer.enqueue(new Frame(f.tag, MessageType.OK, new Empty()));
    }

}
