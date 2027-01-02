package sd.node;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import sd.common.NodeProtocol;

/** In-memory stage outputs kept by a LocalNode. */
final class NodeStore {
    private final ReentrantLock lock = new ReentrantLock();
    // taskId -> stageId -> output
    private final Map<Long, Map<Integer, List<String>>> data = new HashMap<>();
    private final Map<Long, Integer> activeRuns = new HashMap<>();
    private final Set<Long> pendingDrop = new HashSet<>();

    void begin(long taskId) {
        lock.lock();
        try {
            activeRuns.put(taskId, activeRuns.getOrDefault(taskId, 0) + 1);
        } finally {
            lock.unlock();
        }
    }

    void complete(long taskId, int stageId, List<String> output) {
        lock.lock();
        try {
            boolean discard = pendingDrop.contains(taskId);
            activeRuns.put(taskId, activeRuns.get(taskId) - 1);
            if (activeRuns.get(taskId) == 0) activeRuns.remove(taskId);

            if (!discard) {
                Map<Integer, List<String>> stages = data.get(taskId);
                if (stages == null) {
                    stages = new HashMap<>();
                    data.put(taskId, stages);
                }
                stages.put(stageId, new ArrayList<>(output));
            } else if (!activeRuns.containsKey(taskId)) {
                pendingDrop.remove(taskId);
            }
        } finally {
            lock.unlock();
        }
    }

    void abort(long taskId) {
        lock.lock();
        try {
            int left = activeRuns.get(taskId) - 1;
            if (left == 0) {
                activeRuns.remove(taskId);
                pendingDrop.remove(taskId);
            } else {
                activeRuns.put(taskId, left);
            }
        } finally {
            lock.unlock();
        }
    }

    List<String> get(long taskId, int stageId) throws IOException {
        lock.lock();
        try {
            Map<Integer, List<String>> stages = data.get(taskId);
            List<String> value = stages == null ? null : stages.get(stageId);
            if (value == null) {
                throw new IOException("missing reference " + taskId + ":" + stageId);
            }
            return new ArrayList<>(value);
        } finally {
            lock.unlock();
        }
    }

    List<String> resolve(List<NodeProtocol.Ref> refs) throws IOException {
        List<String> result = new ArrayList<>();
        for (NodeProtocol.Ref ref : refs) {
            result.addAll(get(ref.taskId(), ref.stageId()));
        }
        return result;
    }

    void drop(long taskId) {
        lock.lock();
        try {
            data.remove(taskId);
            if (activeRuns.containsKey(taskId)) {
                pendingDrop.add(taskId);
            }
        } finally {
            lock.unlock();
        }
    }
}
