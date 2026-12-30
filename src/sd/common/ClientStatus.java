package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class ClientStatus implements Message {

    public static class TaskInfo {
        public final int tag;
        public final int done;
        public final int total;
        public final int blocked;

        public TaskInfo(int tag, int done, int total, int blocked) {
            this.tag = tag;
            this.done = done;
            this.total = total;
            this.blocked = blocked;
        }
    }

    public final int userUsed;
    public final int userLimit;
    public final int instUsed;
    public final int instLimit;
    public final List<TaskInfo> tasks;

    public ClientStatus(int userUsed, int userLimit, int instUsed, int instLimit, List<TaskInfo> tasks) {
        this.userUsed = userUsed;
        this.userLimit = userLimit;
        this.instUsed = instUsed;
        this.instLimit = instLimit;
        this.tasks = tasks;
    }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeInt(userUsed);
        out.writeInt(userLimit);
        out.writeInt(instUsed);
        out.writeInt(instLimit);
        out.writeInt(tasks.size());
        for (TaskInfo t : tasks) {
            out.writeInt(t.tag);
            out.writeInt(t.done);
            out.writeInt(t.total);
            out.writeInt(t.blocked);
        }
    }

    public static ClientStatus deserialize(DataInputStream in) throws IOException {
        int userUsed = in.readInt();
        int userLimit = in.readInt();
        int instUsed = in.readInt();
        int instLimit = in.readInt();
        int n = in.readInt();
        List<TaskInfo> tasks = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            tasks.add(new TaskInfo(in.readInt(), in.readInt(), in.readInt(), in.readInt()));
        }
        return new ClientStatus(userUsed, userLimit, instUsed, instLimit, tasks);
    }
}
