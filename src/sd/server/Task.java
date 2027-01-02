package sd.server;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import sd.common.ClientStatus;
import sd.common.Empty;
import sd.common.MessageType;
import sd.common.NodeProtocol;
import sd.common.StringList;
import sd.common.TaggedConnection.Frame;
import sd.common.Text;

public class Task {
    private static final ReentrantLock ID_LOCK = new ReentrantLock();
    private static long nextGlobalId = 1;

    private final long globalId;
    private final int tag;
    private final ClientWriter writer;
    private final Stage stageOut;
    private final Map<Integer, StageResult> outputs;
    private final ReentrantLock lock;
    private boolean failure;
    private final String username;
    private final String institution;
    private final TokenManager tokenManager;
    private final NodeRegistry nodeRegistry;
    private int blockedStages = 0;
    private final int totalStages;
    private final ActiveTasks activeTasks;
    private final Set<Integer> usedNodes = new HashSet<>();
    private boolean dropped = false;

    public Task(int tag, ClientWriter writer, Stage stageOut,
                String username, String institution, TokenManager tokenManager,
                int totalStages, ActiveTasks activeTasks, NodeRegistry nodeRegistry) {
        this.globalId = newGlobalId();
        this.tag = tag;
        this.writer = writer;
        this.stageOut = stageOut;
        this.outputs = new HashMap<>();
        this.lock = new ReentrantLock();
        this.username = username;
        this.institution = institution;
        this.tokenManager = tokenManager;
        this.nodeRegistry = nodeRegistry;
        this.totalStages = totalStages;
        this.activeTasks = activeTasks;
    }

    private static long newGlobalId() {
        ID_LOCK.lock();
        try {
            return nextGlobalId++;
        } finally {
            ID_LOCK.unlock();
        }
    }

    public long getGlobalId() {
        return this.globalId;
    }

    public void start(Stage stage, List<String> input) {
        this.lock.lock();
        try {
            stage.setState(StageState.PRONTA);
        } finally {
            this.lock.unlock();
        }
        this.tokenManager.submit(new Job(stage, NodeProtocol.Input.inline(input), -1, this));
    }

    public void stageFinished(Stage s, StageResult result) {
        List<ReadyStage> ready = new ArrayList<>();
        StageResult finalResult = null;
        boolean alreadyFailed;

        this.lock.lock();
        try {
            alreadyFailed = this.failure;
            if (!alreadyFailed) {
                if (result.isRef()) {
                    this.usedNodes.add(result.nodeId());
                }
                this.outputs.put(s.getId(), result);
                s.setState(StageState.FEITA);

                if (s == this.stageOut) {
                    this.activeTasks.remove(this.tag);
                    finalResult = result;
                } else {
                    for (Stage next : s.getNextStages()) {
                        if (next.remStage()) {
                            List<StageResult> prev = new ArrayList<>();
                            for (Stage p : next.getPrevStages()) {
                                prev.add(this.outputs.get(p.getId()));
                            }
                            next.setState(StageState.PRONTA);
                            ready.add(new ReadyStage(next, prev));
                        }
                    }
                }
            }
        } finally {
            this.lock.unlock();
        }

        if (alreadyFailed) {
            if (result.isRef()) {
                this.lock.lock();
                try {
                    this.usedNodes.add(result.nodeId());
                } finally {
                    this.lock.unlock();
                }
                cleanupRefs(true);
            }
            return;
        }

        if (finalResult != null) {
            try {
                List<String> output = materialize(finalResult);
                if (!isFailed()) {
                    this.writer.enqueue(
                            new Frame(this.tag, MessageType.RESULTADO, new StringList(output)));
                }
            } catch (IOException e) {
                stageFailed("could not fetch result: " + e.getMessage());
            } finally {
                cleanupRefs(false);
            }
            return;
        }

        for (ReadyStage r : ready) {
            if (isFailed()) {
                continue;
            }
            try {
                BuiltInput built = buildInput(r.results);
                Job job = new Job(r.stage, built.input, built.preferredNodeId, this);
                this.tokenManager.submit(job);
            } catch (IOException e) {
                stageFailed("could not fetch stage input: " + e.getMessage());
            }
        }
    }

    private static class ReadyStage {
        final Stage stage;
        final List<StageResult> results;

        ReadyStage(Stage stage, List<StageResult> results) {
            this.stage = stage;
            this.results = results;
        }
    }

    private static class BuiltInput {
        final NodeProtocol.Input input;
        final int preferredNodeId;

        BuiltInput(NodeProtocol.Input input, int preferredNodeId) {
            this.input = input;
            this.preferredNodeId = preferredNodeId;
        }
    }

    private BuiltInput buildInput(List<StageResult> results) throws IOException {
        int nodeId = -1;
        boolean allRefs = true;

        for (StageResult r : results) {
            if (!r.isRef()) {
                allRefs = false;
                break;
            }
            if (nodeId == -1) {
                nodeId = r.nodeId();
            } else if (nodeId != r.nodeId()) {
                allRefs = false;
                break;
            }
        }

        if (allRefs) {
            List<NodeProtocol.Ref> refs = new ArrayList<>();
            for (StageResult r : results) {
                refs.add(new NodeProtocol.Ref(r.taskId(), r.stageId()));
            }
            return new BuiltInput(NodeProtocol.Input.refs(refs), nodeId);
        }

        List<String> input = new ArrayList<>();
        for (StageResult r : results) {
            input.addAll(materialize(r));
        }
        return new BuiltInput(NodeProtocol.Input.inline(input), -1);
    }

    private List<String> materialize(StageResult r) throws IOException {
        if (!r.isRef()) {
            return r.inline();
        }
        List<NodeProtocol.Ref> refs = new ArrayList<>();
        refs.add(new NodeProtocol.Ref(r.taskId(), r.stageId()));
        return this.nodeRegistry.fetch(r.nodeId(), refs);
    }

    List<String> fetchRefs(int nodeId, List<NodeProtocol.Ref> refs) throws IOException {
        if (nodeId < 0) {
            throw new IOException("missing local node for references");
        }
        return this.nodeRegistry.fetch(nodeId, refs);
    }

    private void cleanupRefs(boolean force) {
        List<Integer> nodes = null;
        this.lock.lock();
        try {
            if (this.dropped && !force) {
                return;
            }
            this.dropped = true;
            if (!this.usedNodes.isEmpty()) {
                nodes = new ArrayList<>(this.usedNodes);
            }
        } finally {
            this.lock.unlock();
        }
        if (nodes != null) {
            for (int nodeId : nodes) {
                this.nodeRegistry.drop(nodeId, this.globalId);
            }
        }
    }

    public void stageFailed(String reason) {
        boolean first = false;
        this.lock.lock();
        try {
            if (!this.failure) {
                this.failure = true;
                this.activeTasks.remove(this.tag);
                this.writer.enqueue(new Frame(this.tag, MessageType.ERRO, new Text(reason)));
                first = true;
            }
        } finally {
            this.lock.unlock();
        }
        if (first) {
            cleanupRefs(false);
        }
    }

    public ClientStatus.TaskInfo getInfo() {
        this.lock.lock();
        try {
            return new ClientStatus.TaskInfo(this.tag, this.outputs.size(), this.totalStages, this.blockedStages);
        } finally {
            this.lock.unlock();
        }
    }

    public void stageStarted(Stage s) {
        this.lock.lock();
        try {
            s.setState(StageState.CORRENDO);
        } finally {
            this.lock.unlock();
        }
    }

    public String getUsername() {
        return this.username;
    }

    public String getInstitution() {
        return this.institution;
    }

    public boolean isFailed() {
        this.lock.lock();
        try {
            return this.failure;
        } finally {
            this.lock.unlock();
        }
    }

    public void stageBlocked(Stage s) {
        this.lock.lock();
        try {
            if (this.failure)
                return;
            if (s.getState() == StageState.PRONTA) {
                s.setState(StageState.BLOQUEADA);
                if(++this.blockedStages == 1) this.writer.enqueue(new Frame(this.tag, MessageType.NOTIF_BLOQUEADA, new Text("tokens")));
            }
        } finally {
            this.lock.unlock();
        }
    }

    public void stageResumed(Stage s) {
        this.lock.lock();
        try {
            if (this.failure)
                return;
            if (s.getState() == StageState.BLOQUEADA) {
                s.setState(StageState.PRONTA);
                if(--this.blockedStages == 0) this.writer.enqueue(new Frame(this.tag, MessageType.NOTIF_RETOMADA, new Empty()));
            }
        } finally {
            this.lock.unlock();
        }
    }
}
