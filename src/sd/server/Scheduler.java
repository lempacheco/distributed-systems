package sd.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class Scheduler {
    private final ReentrantLock lock;
    private final Map<String, ArrayDeque<Job>> queue;
    private final Map<String, Condition> condition;
    private final Map<String, Integer> workers = new HashMap<>();

    public Scheduler () {
        this.lock = new ReentrantLock();
        this.queue = new HashMap<String, ArrayDeque<Job>>();
        this.condition = new HashMap<String,Condition>();
    }

    public void addWorkers(String type, int n) {
        this.lock.lock();
        try {
            this.workers.put(type, this.workers.getOrDefault(type, 0) + n);
        } finally {
            this.lock.unlock();
        }
    }

    public void workerLeft(String type) {
        List<Job> orphans = new ArrayList<>();
        this.lock.lock();
        try {
            int left = this.workers.get(type) - 1;
            this.workers.put(type, left);
            ArrayDeque<Job> jobs = this.queue.get(type);
            if (left == 0 && jobs != null) {
                orphans.addAll(jobs);
                jobs.clear();
            }
        } finally {
            this.lock.unlock();
        }
        // outside the lock: error() takes the task lock
        for (Job j : orphans) {
            j.error("no agents of type " + type);
        }
    }

    public void enqueueJob(Job j) {
        if (!tryEnqueue(j)) {
            j.error("no agents of type " + j.getType());
        }
    }

    private boolean tryEnqueue(Job j) {
        this.lock.lock();
        try {
            if (this.workers.getOrDefault(j.getType(), 0) == 0) return false;

            ArrayDeque<Job> arrayDeque = this.queue.get(j.getType());
            if (arrayDeque == null) {
                arrayDeque = new ArrayDeque<Job>();
                this.queue.put(j.getType(), arrayDeque);
                this.condition.put(j.getType(), lock.newCondition());
            }

            arrayDeque.add(j);
            this.condition.get(j.getType()).signal();
            return true;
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

            Job job = null;
            int preferred = agent.getNodeId();
            for (Iterator<Job> it = arrayDeque.iterator(); it.hasNext();) {
                Job candidate = it.next();
                if (candidate.getPreferredNodeId() == preferred) {
                    job = candidate;
                    it.remove();
                    break;
                }
            }
            if (job == null) {
                job = arrayDeque.poll();
            }
            agent.rpcStarted();
            return job;
        } finally {
            this.lock.unlock();
        }
    }

    public Map<String, Integer> queueSizes() {
        this.lock.lock();
        try {
            Map<String, Integer> sizes = new HashMap<>();
            for (Map.Entry<String, ArrayDeque<Job>> e : this.queue.entrySet()) {
                sizes.put(e.getKey(), e.getValue().size());
            }
            return sizes;
        } finally {
            this.lock.unlock();
        }
    }

    public boolean markRemoving(Agent agent, ClientWriter requester, int tag) {
        this.lock.lock();
        try {
            if (!agent.beginRemoval(requester, tag)) {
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
