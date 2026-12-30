package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class AgentId implements Message {
    private final int id;

    public AgentId(int id) {
        this.id = id;
    }

    public int id() {return id;}

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeInt(id);
    }

    public static AgentId deserialize(DataInputStream in) throws IOException {
        return new AgentId(in.readInt());
    }
}
