package sd.server;

import java.util.ArrayList;

public class Agent {
    private int id;
    private String type;
    private String host;
    private int port;
    private int N;
    private ArrayList<AgentConnection> connections;

    public Agent(int id, String type, String host, int port, int N, ArrayList<AgentConnection> connections) {
        this.id = id;
        this.type = type;
        this.host = host;
        this.port = port;
        this.N = N;
        this.connections = connections;
    }
}
