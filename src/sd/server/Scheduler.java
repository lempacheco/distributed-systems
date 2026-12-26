package sd.server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class Scheduler {
    private final ReentrantLock lock;
    private final Map<String, ArrayDeque<Job>> queue;
    private final Map<String, Condition> condition;

    public Scheduler () {
        this.lock = new ReentrantLock();
        this.queue = new HashMap<String, ArrayDeque<Job>>();
        this.condition = new HashMap<String,Condition>();
    }

    public void enqueueJob (Job j) {
        this.lock.lock();
        try {
            ArrayDeque<Job> arrayDeque = this.queue.get(j.getType());
            if (arrayDeque == null) {
                arrayDeque = new ArrayDeque<Job>();
                this.queue.put(j.getType(), arrayDeque);
                this.condition.put(j.getType(), lock.newCondition());
            }

            arrayDeque.add(j);
            this.condition.get(j.getType()).signal();
        } finally {
            this.lock.unlock();
        }
    }

    public Job takeJob (Agent agent) throws InterruptedException {
        String type = agent.getType();

        this.lock.lock();
        try {
            ArrayDeque<Job> arrayDeque = this.queue.get(type);
            if (arrayDeque == null) {
                arrayDeque = new ArrayDeque<Job>();
                this.queue.put(type, arrayDeque);
                this.condition.put(type, lock.newCondition());
            }

            Condition c = this.condition.get(type);
            while (agent.getState() == AgentState.ACTIVE && arrayDeque.isEmpty()) {
                c.await();
            }

            if (agent.getState() != AgentState.ACTIVE) {
                return null;
            }

            Job job = arrayDeque.poll();
            agent.rpcStarted();
            return job;
        } finally {
            this.lock.unlock();
        }
    }

    public boolean markRemoving(Agent agent) {
        this.lock.lock();
        try {
            if (!agent.beginRemoval()) {
                return false;
            }
            Condition c = this.condition.get(agent.getType());
            if (c != null) {
                c.signalAll();
            }
            return true;
        } finally {
            this.lock.unlock();
        }
    }

}
