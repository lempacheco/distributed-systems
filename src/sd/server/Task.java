package sd.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import sd.common.ClientStatus;
import sd.common.Empty;
import sd.common.MessageType;
import sd.common.StringList;
import sd.common.TaggedConnection.Frame;
import sd.common.Text;

public class Task {
    private final int tag;
    private final ClientWriter writer;
    private final Stage stageOut;
    private final Map<Integer, List<String>> outputs;
    private final ReentrantLock lock;
    private boolean failure;
    private final String username;
    private final String institution;
    private final TokenManager tokenManager;
    private int blockedStages = 0;
    private final int totalStages;
    private final ActiveTasks activeTasks;

    public Task(int tag, ClientWriter writer, Stage stageOut,
                String username, String institution, TokenManager tokenManager,
                int totalStages, ActiveTasks activeTasks) {
        this.tag = tag;
        this.writer = writer;
        this.stageOut = stageOut;
        this.outputs = new HashMap<>();
        this.lock = new ReentrantLock();
        this.username = username;
        this.institution = institution;
        this.tokenManager = tokenManager;
        this.totalStages = totalStages;
        this.activeTasks = activeTasks;
    }

    public void start(Stage stage, List<String> input) {
        this.lock.lock();
        try {
            stage.setState(StageState.PRONTA);
        } finally {
            this.lock.unlock();
        }
        this.tokenManager.submit(new Job(stage, input, this));
    }

    public void stageFinished(Stage s, List<String> output) {
        List<Job> readyJobs = new ArrayList<>();

        this.lock.lock();
        try {
            if (this.failure)
                return;

            this.outputs.put(s.getId(), output);
            s.setState(StageState.FEITA);

            if (s == this.stageOut) {
                this.activeTasks.remove(this.tag);
                this.writer.enqueue(
                        new Frame(this.tag, MessageType.RESULTADO, new StringList(output)));
                return;
            }

            for (Stage next : s.getNextStages()) {
                if (next.remStage()) {
                    List<String> nextInput = new ArrayList<>();
                    for (Stage prev : next.getPrevStages()) {
                        nextInput.addAll(this.outputs.get(prev.getId()));
                    }

                    next.setState(StageState.PRONTA);
                    readyJobs.add(new Job(next, nextInput, this));
                }
            }
        } finally {
            this.lock.unlock();
        }

        for (Job j : readyJobs) {
            this.tokenManager.submit(j);
        }
    }

    public void stageFailed(String reason) {
        this.lock.lock();
        try {
            if (this.failure)
                return;
            else {
                this.failure = true;
                this.activeTasks.remove(this.tag);
                this.writer.enqueue(new Frame(this.tag, MessageType.ERRO, new Text(reason)));
            }
        } finally {
            this.lock.unlock();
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
