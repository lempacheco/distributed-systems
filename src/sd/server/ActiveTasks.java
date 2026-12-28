package sd.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/** Running tasks of one client connection. Lock order: task -> active tasks. */
public class ActiveTasks {
    private static final int MAX_TASKS = 256;

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<Integer, Task> tasks = new HashMap<>();

    public boolean add(int tag, Task task) {
        lock.lock();
        try {
            if (tasks.size() >= MAX_TASKS) return false;
            tasks.put(tag, task);
            return true;
        } finally {
            lock.unlock();
        }
    }

    public void remove(int tag) {
        lock.lock();
        try {
            tasks.remove(tag);
        } finally {
            lock.unlock();
        }
    }

    public List<Task> snapshot() {
        lock.lock();
        try {
            return new ArrayList<>(tasks.values());
        } finally {
            lock.unlock();
        }
    }
}
