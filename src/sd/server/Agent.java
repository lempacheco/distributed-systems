package sd.server;

import java.util.ArrayList;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class Agent {
    private int id;
    private String type;
    private String host;
    private int port;
    private int N;
    private ArrayList<AgentConnection> connections;
    private volatile AgentState state;
    private int activeRPCs;
    private final ReentrantLock rpcLock;
    private final Condition rpcsZero;

    public Agent(int id, String type, String host, int port, int N, ArrayList<AgentConnection> connections) {
        this.id = id;
        this.type = type;
        this.host = host;
        this.port = port;
        this.N = N;
        this.connections = connections;
        this.state = AgentState.ACTIVE;
        this.activeRPCs = 0;
        this.rpcLock = new ReentrantLock();
        this.rpcsZero = this.rpcLock.newCondition();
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
            if (this.activeRPCs == 0) {
                this.rpcsZero.signalAll();
            }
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

    private void closeConnections() {
        for (AgentConnection connection : this.connections) {
            connection.close();
        }
    }

    void finishRemoval() {
        if (this.state != AgentState.REMOVING) {
            throw new IllegalStateException("agent is not being removed");
        }

        boolean interrupted = false;
        this.rpcLock.lock();
        try {
            while (this.activeRPCs > 0) {
                try {
                    this.rpcsZero.await();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } finally {
            this.rpcLock.unlock();
        }

        try {
            closeConnections();
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    boolean beginRemoval() {
        if (this.state != AgentState.ACTIVE) {
            return false;
        }
        this.state = AgentState.REMOVING;
        return true;
    }

    public AgentState getState() {
        return this.state;
    }

    public String getType() {
        return this.type;
    }
}
