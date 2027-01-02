package sd.server;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

import sd.common.Empty;
import sd.common.MessageType;
import sd.common.SystemStatus;
import sd.common.TaggedConnection.Frame;

public class Agent {
    private int id;
    private String type;
    private String host;
    private int port;
    private int N;
    private AgentState state;
    private int activeRPCs;
    private final ReentrantLock rpcLock;
    private int workers;
    private ClientWriter requester;
    private int requestTag;
    private final List<AgentConnection> connections;
    private final int nodeId;

    public Agent(int id, String type, String host, int port, int N, int nodeId, List<AgentConnection> connections) {
        this.id = id;
        this.type = type;
        this.host = host;
        this.port = port;
        this.N = N;
        this.workers = N;
        this.state = AgentState.ACTIVE;
        this.activeRPCs = 0;
        this.rpcLock = new ReentrantLock();
        this.nodeId = nodeId;
        this.connections = new ArrayList<>(connections);
    }

    void rpcStarted() {
        this.rpcLock.lock();
        try {
            this.activeRPCs++;
        } finally {
            this.rpcLock.unlock();
        }
    }

    void rpcFinished() {
        this.rpcLock.lock();
        try {
            if (this.activeRPCs <= 0) {
                throw new IllegalStateException("rpcFinished without matching rpcStarted");
            }
            this.activeRPCs--;
        } finally {
            this.rpcLock.unlock();
        }
    }

    int getActiveRPCs() {
        this.rpcLock.lock();
        try {
            return this.activeRPCs;
        } finally {
            this.rpcLock.unlock();
        }
    }

    boolean beginRemoval(ClientWriter requester, int tag) {
        this.rpcLock.lock();
        try {
            if (this.state != AgentState.ACTIVE || this.workers == 0) {
                return false;
            }
            this.state = AgentState.REMOVING;
            this.requester = requester;
            this.requestTag = tag;
            return true;
        } finally {
            this.rpcLock.unlock();
        }
    }

    boolean workerLeft() {
        this.rpcLock.lock();
        try {
            return --this.workers == 0;
        } finally {
            this.rpcLock.unlock();
        }
    }

    void confirmRemoval() {
        this.rpcLock.lock();
        try {
            if (this.requester != null) {
                this.requester.enqueue(new Frame(this.requestTag, MessageType.OK, new Empty()));
            }
        } finally {
            this.rpcLock.unlock();
        }
    }

    int getId() {
        return this.id;
    }

    SystemStatus.AgentInfo getInfo() {
        return new SystemStatus.AgentInfo(this.id, this.type, this.host, this.port,
                this.N, getActiveRPCs(), getState().name());
    }

    public AgentState getState() {
        this.rpcLock.lock();
        try {
            return this.state;
        } finally {
            this.rpcLock.unlock();
        }
    }

    public String getType() {
        return this.type;
    }

    List<AgentConnection> getConnections() {
        return new ArrayList<>(this.connections);
    }

    public String getHost() {
        return this.host;
    }

    public int getPort() {
        return this.port;
    }

    public int getNodeId() {
        return this.nodeId;
    }
}
