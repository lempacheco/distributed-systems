package sd.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class AgentRegistry {
    private final HashMap<String, ArrayList<Agent>> tipoAgentes;
    private final HashMap<Integer, Agent> agentes;
    private int count = 1;
    private final ReentrantReadWriteLock lock;

    public AgentRegistry () {
        this.tipoAgentes = new HashMap<>();
        this.agentes = new HashMap<>();
        this.lock = new ReentrantReadWriteLock();
    }

    public boolean hasType(String type) {
        lock.readLock().lock();
        try {
            ArrayList<Agent> list = this.tipoAgentes.get(type);
            if (list == null) {
                return false;
            }
            for (Agent agent : list) {
                if (agent.getState() == AgentState.ACTIVE) {
                    return true;
                }
            }
            return false;
        } finally {
            lock.readLock().unlock();
        }
    }

    public int registAgent(String type, String host, int port, int N) {
        lock.writeLock().lock();
        try {
            int id = count++;
            Agent agent = new Agent(id, type, host, port, N);

            agentes.put(id, agent);

            ArrayList<Agent> list = tipoAgentes.get(type);
            if (list == null) {
                list = new ArrayList<>();
                tipoAgentes.put(type, list);
            }
            list.add(agent);

            return id;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Agent getAgent(int id) {
        lock.readLock().lock();
        try {
            return agentes.get(id);
        } finally {
            lock.readLock().unlock();
        }
    }

    public List<Agent> getAgents() {
        lock.readLock().lock();
        try {
            return new ArrayList<>(agentes.values());
        } finally {
            lock.readLock().unlock();
        }
    }

    public boolean removeAgent(int id) {
        lock.writeLock().lock();
        try {
            Agent agent = agentes.remove(id);
            if (agent == null) {
                return false;
            }

            ArrayList<Agent> list = tipoAgentes.get(agent.getType());
            if (list != null) {
                list.remove(agent);
                if (list.isEmpty()) {
                    tipoAgentes.remove(agent.getType());
                }
            }
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }
}