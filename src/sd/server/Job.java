package sd.server;

import java.io.IOException;
import java.util.List;
import sd.common.NodeProtocol;

public class Job {
    private final Stage stage;
    private final NodeProtocol.Input input;
    private final int preferredNodeId;
    private final Task task;

    public Job(Stage stage, NodeProtocol.Input input, int preferredNodeId, Task task) {
        this.stage = stage;
        this.input = input;
        this.preferredNodeId = preferredNodeId;
        this.task = task;
    }

    public String getType() {
        return this.stage.getType();
    }

    public int getStageId() {
        return this.stage.getId();
    }

    public long getTaskId() {
        return this.task.getGlobalId();
    }

    public NodeProtocol.Input getInput() {
        return this.input;
    }

    public int getPreferredNodeId() {
        return this.preferredNodeId;
    }

    public List<String> materializeInput() throws IOException {
        if (!this.input.isRefs()) {
            return this.input.strings();
        }
        return this.task.fetchRefs(this.preferredNodeId, this.input.refs());
    }

    public void success(StageResult output) {
        this.task.stageFinished(this.stage, output);
    }

    public void error(String err) {
        this.task.stageFailed(err);
    }

    public void updateStage() {
        this.task.stageStarted(this.stage);
    }

    public String getUsername() {
        return this.task.getUsername();
    }

    public String getInstitution() {
        return this.task.getInstitution();
    }

    public boolean isCancelled() {
        return this.task.isFailed();
    }

    public void blocked() {
        this.task.stageBlocked(this.stage);
    }

    public void resumed() {
        this.task.stageResumed(this.stage);
    }
}
