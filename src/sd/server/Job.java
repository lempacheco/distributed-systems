package sd.server;

import java.util.ArrayList;
import java.util.List;

public class Job {
    private final Stage stage;
    private final List<String> input;
    private final Task task;

    public Job(Stage stage, List<String> input, Task task) {
        this.stage = stage;
        this.input = input;
        this.task = task;
    }

    public String getType() {
        return this.stage.getType();
    }

    public List<String> getInput() {
        return new ArrayList<>(this.input);
    }

    public void success(List<String> output) {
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
