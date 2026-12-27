package sd.server;

import java.io.IOException;
import java.util.List;

public class AgentWorker implements Runnable{
    private final Agent agent;
    private final AgentConnection connection;
    private final Scheduler scheduler;
    private final AgentRegistry registry;

    public AgentWorker (Agent agent, AgentConnection connection, Scheduler scheduler, AgentRegistry registry) {
        this.agent = agent;
        this.connection = connection;
        this.scheduler = scheduler;
        this.registry = registry;
    }

    @Override
    public void run() {
        try {
            while(true) {
                Job j = this.scheduler.takeJob(this.agent);
                if (j == null) {
                    return;
                }
                try {
                    j.updateStage();
                    List<String> output;
                    try {
                        output = this.connection.call(j.getInput());
                    } catch (IOException e) {
                        j.error("Call unsuccessful");
                        return;
                    }
                    j.success(output);
                } finally {
                    this.agent.rpcFinished();
                }
            }
        } catch (InterruptedException e) {
        } finally {
            this.connection.close();
            this.scheduler.workerLeft(this.agent.getType());
            if (this.agent.workerLeft()) {
                this.registry.removeAgent(this.agent.getId());
                this.agent.confirmRemoval();
            }
        }
    }
}
