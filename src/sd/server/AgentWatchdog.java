package sd.server;

public class AgentWatchdog implements Runnable {
    private final AgentRegistry registry;
    private final int maxSeconds;

    public AgentWatchdog(AgentRegistry registry, int maxSeconds) {
        this.registry = registry;
        this.maxSeconds = maxSeconds;
    }

    @Override
    public void run() {
        try {
            while (true) {
                Thread.sleep(1000);
                for (Agent agent : registry.getAgents()) {
                    for (AgentConnection c : agent.getConnections()) {
                        c.tick(maxSeconds);
                    }
                }
            }
        } catch (InterruptedException e) {
        }
    }
}
