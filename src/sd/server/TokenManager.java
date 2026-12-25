package sd.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.locks.ReentrantLock;

public class TokenManager {

    private final int cost;      
    private final int limitUser;  
    private final int limitInst;  
    private final Scheduler scheduler;

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, Integer> userUsed = new HashMap<>();
    private final Map<String, Integer> instUsed = new HashMap<>();
    private final Queue<Job> blocked = new ArrayDeque<>();

    public TokenManager(int cost, int limitUser, int limitInst, Scheduler scheduler) {
        if (cost <= 0) {
            throw new IllegalArgumentException("cost T must be > 0");
        }
        if (limitUser < cost) {
            throw new IllegalArgumentException("limit LC must be >= T");
        }
        if (limitInst < cost) {
            throw new IllegalArgumentException("limit LI must be >= T");
        }
        this.cost = cost;
        this.limitUser = limitUser;
        this.limitInst = limitInst;
        this.scheduler = scheduler;
    }

    public void submit(Job job) {
        boolean dispatch;
        lock.lock();
        try {
            if (job.isCancelled()) {
                return;
            }

            String user = job.getUsername();
            String inst = job.getInstitution();
            int u = userUsed.getOrDefault(user, 0);
            int i = instUsed.getOrDefault(inst, 0);

            if (u + cost <= limitUser && i + cost <= limitInst) {
                userUsed.put(user, u + cost);
                instUsed.put(inst, i + cost);
                dispatch = true;
            } else {
                blocked.add(job);
                dispatch = false;
            }
        } finally {
            lock.unlock();
        }

        if (dispatch) {
            scheduler.enqueueJob(job);
        } else {
            job.blocked();
        }
    }

    public void resetUser(String username) {
        List<Job> toDispatch;
        lock.lock();
        try {
            userUsed.put(username, 0);
            toDispatch = drainEligible();
        } finally {
            lock.unlock();
        }
        dispatchAll(toDispatch);
    }

    public void resetInstitution(String institution) {
        List<Job> toDispatch;
        lock.lock();
        try {
            instUsed.put(institution, 0);
            toDispatch = drainEligible();
        } finally {
            lock.unlock();
        }
        dispatchAll(toDispatch);
    }

    private List<Job> drainEligible() {
        List<Job> ready = new ArrayList<>();
        int remaining = blocked.size();

        for (int k = 0; k < remaining; k++) {
            Job job = blocked.poll();
            if (job.isCancelled()) {
                continue;
            }

            String user = job.getUsername();
            String inst = job.getInstitution();
            int u = userUsed.getOrDefault(user, 0);
            int i = instUsed.getOrDefault(inst, 0);

            if (u + cost <= limitUser && i + cost <= limitInst) {
                userUsed.put(user, u + cost);
                instUsed.put(inst, i + cost);
                ready.add(job);
            } else {
                blocked.add(job);
            }
        }

        return ready;
    }

    private void dispatchAll(List<Job> ready) {
        for (Job job : ready) {
            job.resumed();
            scheduler.enqueueJob(job);
        }
    }

    public int getUserUsage(String username) {
        lock.lock();
        try {
            return userUsed.getOrDefault(username, 0);
        } finally {
            lock.unlock();
        }
    }

    public int getInstitutionUsage(String institution) {
        lock.lock();
        try {
            return instUsed.getOrDefault(institution, 0);
        } finally {
            lock.unlock();
        }
    }

    public int getCost() {
        return cost;
    }

    public int getLimitUser() {
        return limitUser;
    }

    public int getLimitInstitution() {
        return limitInst;
    }
}
