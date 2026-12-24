package sd.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

import sd.common.Message;
import sd.common.MessageType;
import sd.common.TaggedConnection.Frame;

public class Task {
    private final int tag;
    private final ClientWriter writer;
    private final Stage stageOut;
    private final Map<String, List<String>> outputs;
    private final ReentrantLock lock;
    private boolean failure;
    private final Scheduler scheduler;

    public Task (int tag, ClientWriter writer, Stage stageOut, Scheduler scheduler) {
        this.tag = tag;
        this.writer = writer;
        this.stageOut = stageOut;
        this.outputs = new HashMap<>();
        this.lock = new ReentrantLock();
        this.scheduler = scheduler;
    }

    public void start(Stage stage, List<String> input) {
        stage.setState(StageState.PRONTA);
        this.scheduler.enqueueJob(new Job(stage, input, this));
    }

    public void stageFinished(Stage s, List<String> output) {
        this.lock.lock();
        try {
            if (this.failure) return;
            this.outputs.put(s.getId(),output);
            s.setState(StageState.FEITA);
            if(s == this.stageOut) {
                this.writer.enqueue(new Frame(this.tag, MessageType.RESULTADO.code, Message.encodeStrings(output)));
                return;
            }

            for (Stage next : s.getNextStages()) {
                if (next.remStage()) {
                    List<String> nextInput = new ArrayList<>();
                    for (Stage prev : next.getPrevStages()) {
                        nextInput.addAll(this.outputs.get(prev.getId()));
                    }

                    next.setState(StageState.PRONTA);
                    this.scheduler.enqueueJob(new Job(next, nextInput, this));
                }
            }
        } finally {
            this.lock.unlock();
        }
    }

    public void stageFailed(String reason) {
        this.lock.lock();
        try {
            if (this.failure) return;
            else {
                this.failure = true;
                this.writer.enqueue(new Frame(this.tag, MessageType.ERRO.code, Message.encodeText(reason)));
            }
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
}
