package sd.server;

import java.util.ArrayList;
import java.util.HashMap;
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
            return list != null && !list.isEmpty();
            
        } finally {
            lock.readLock().unlock();
        }
    }

    public int registAgent(String type, String host, int port, int N, ArrayList<AgentConnection> conns) {
        lock.writeLock().lock();
        try {
            int id = count++;
            Agent agent = new Agent(id, type, host, port, N, conns);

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
}