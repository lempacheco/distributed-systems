package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SystemStatus implements Message {

    public static class AgentInfo {
        public final int id;
        public final String type;
        public final String host;
        public final int port;
        public final int slots;
        public final int active;
        public final String state;

        public AgentInfo(int id, String type, String host, int port, int slots, int active, String state) {
            this.id = id;
            this.type = type;
            this.host = host;
            this.port = port;
            this.slots = slots;
            this.active = active;
            this.state = state;
        }
    }

    public final List<AgentInfo> agents;
    public final Map<String, Integer> queued;

    public SystemStatus(List<AgentInfo> agents, Map<String, Integer> queued) {
        this.agents = agents;
        this.queued = queued;
    }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeInt(agents.size());
        for (AgentInfo a : agents) {
            out.writeInt(a.id);
            out.writeUTF(a.type);
            out.writeUTF(a.host);
            out.writeInt(a.port);
            out.writeInt(a.slots);
            out.writeInt(a.active);
            out.writeUTF(a.state);
        }
        out.writeInt(queued.size());
        for (Map.Entry<String, Integer> e : queued.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeInt(e.getValue());
        }
    }

    public static SystemStatus deserialize(DataInputStream in) throws IOException {
        int n = in.readInt();
        List<AgentInfo> agents = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            agents.add(new AgentInfo(in.readInt(), in.readUTF(), in.readUTF(),
                    in.readInt(), in.readInt(), in.readInt(), in.readUTF()));
        }
        int m = in.readInt();
        Map<String, Integer> queued = new HashMap<>();
        for (int i = 0; i < m; i++) {
            queued.put(in.readUTF(), in.readInt());
        }
        return new SystemStatus(agents, queued);
    }
}
