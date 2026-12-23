package sd.server;

import java.io.IOException;
import java.util.List;

public class AgentWorker implements Runnable{
    private final String type;
    private final AgentConnection connection;
    private final Scheduler scheduler;

    public AgentWorker (String type, AgentConnection connection, Scheduler scheduler) {
        this.type = type;
        this.connection = connection;
        this.scheduler = scheduler;
    }

    @Override
    public void run() {
        try {
            while(true) {
                Job j = this.scheduler.takeJob(this.type);
                j.updateStage();
                List<String> output;
                try {
                    output = this.connection.call(j.getInput());
                } catch (IOException e) {
                    j.error("Call unsuccessful");
                    return;
                }   
                j.success(output);
            }
        } catch (InterruptedException e) {
        } finally {
            this.connection.close();
        }
    }
}
