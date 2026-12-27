package sd.server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.locks.ReentrantLock;

public class TokenManager {

    /** Consumption of one client or one institution in its current window. */
    private static class Account {
        final int limit;
        final ReentrantLock lock = new ReentrantLock();
        int used = 0;
        final Queue<Job> blocked = new ArrayDeque<>(); // stages waiting for this account's next window

        Account(int limit) {
            this.limit = limit;
        }

        boolean hasRoom(int cost) {
            return limit - used >= cost;
        }
    }

    private final int cost;       // T
    private final int limitUser;  // LC
    private final int limitInst;  // LI
    private final Scheduler scheduler;

    private final ReentrantLock accountsLock = new ReentrantLock(); // protects the two maps only
    private final Map<String, Account> users = new HashMap<>();
    private final Map<String, Account> institutions = new HashMap<>();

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

    /** Sends the stage to the scheduler, or keeps it blocked if a limit would be exceeded. */
    public void submit(Job job) {
        if (job.isCancelled()) {
            return;
        }
        if (admit(job)) {
            job.resumed(); // no effect unless the stage was blocked before
            scheduler.enqueueJob(job);
        }
    }

    /** Checks and consumes both limits in one critical section, or queues the job where it is blocked. */
    private boolean admit(Job job) {
        Account user = getOrCreate(users, job.getUsername(), limitUser);
        Account inst = getOrCreate(institutions, job.getInstitution(), limitInst);

        user.lock.lock();
        try {
            inst.lock.lock();
            try {
                if (user.hasRoom(cost) && inst.hasRoom(cost)) {
                    user.used += cost;
                    inst.used += cost;
                    return true;
                }

                Account full = user.hasRoom(cost) ? inst : user;
                full.blocked.add(job);
                // still inside the locks: a new window cannot resume the job before it is marked
                job.blocked();
                return false;
            } finally {
                inst.lock.unlock();
            }
        } finally {
            user.lock.unlock();
        }
    }

    public void resetUser(String username) {
        openWindow(find(users, username));
    }

    public void resetInstitution(String institution) {
        openWindow(find(institutions, institution));
    }

    private void openWindow(Account account) {
        if (account == null) {
            return; // nothing consumed yet
        }

        account.lock.lock();
        try {
            account.used = 0;
        } finally {
            account.lock.unlock();
        }
c
        Job job = nextToRetry(account);
        while (job != null) {
            submit(job);
            job = nextToRetry(account);
        }
    }

    /** Removes the oldest blocked job, or returns null if there is none or the account is full. */
    private Job nextToRetry(Account account) {
        account.lock.lock();
        try {
            return account.hasRoom(cost) ? account.blocked.poll() : null;
        } finally {
            account.lock.unlock();
        }
    }

    private Account getOrCreate(Map<String, Account> accounts, String name, int limit) {
        accountsLock.lock();
        try {
            Account account = accounts.get(name);
            if (account == null) {
                account = new Account(limit);
                accounts.put(name, account);
            }
            return account;
        } finally {
            accountsLock.unlock();
        }
    }

    private Account find(Map<String, Account> accounts, String name) {
        accountsLock.lock();
        try {
            return accounts.get(name);
        } finally {
            accountsLock.unlock();
        }
    }

    private int usageOf(Account account) {
        if (account == null) {
            return 0;
        }
        account.lock.lock();
        try {
            return account.used;
        } finally {
            account.lock.unlock();
        }
    }

    public int getUserUsage(String username) {
        return usageOf(find(users, username));
    }

    public int getInstitutionUsage(String institution) {
        return usageOf(find(institutions, institution));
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
