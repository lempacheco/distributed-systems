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
                    if (j.isCancelled()) {
                        continue;
                    }
                    
                    j.updateStage();
                    List<String> output = this.connection.call(j.getInput());
                    j.success(output);
                } catch (IOException e) {
                    j.error("Call unsuccessful");
                    return;
                } catch (Throwable e) {
                    j.error("Unexpected failure while executing the stage");
                    return;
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
