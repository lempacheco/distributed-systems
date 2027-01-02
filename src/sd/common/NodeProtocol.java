package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Minimal binary protocol between the coordinator and a LocalNode. */
public final class NodeProtocol {
    public static final int RUN = 1;
    public static final int FETCH = 2;
    public static final int DROP = 3;
    public static final int OK = 10;
    public static final int ERROR = 11;

    private NodeProtocol() {}

    /** Reference to a stage output kept by a LocalNode. */
    public static final class Ref {
        private final long taskId;
        private final int stageId;

        public Ref(long taskId, int stageId) {
            this.taskId = taskId;
            this.stageId = stageId;
        }

        public long taskId() { return taskId; }
        public int stageId() { return stageId; }

        public void serialize(DataOutputStream out) throws IOException {
            out.writeLong(taskId);
            out.writeInt(stageId);
        }

        public static Ref deserialize(DataInputStream in) throws IOException {
            return new Ref(in.readLong(), in.readInt());
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Ref other)) return false;
            return taskId == other.taskId && stageId == other.stageId;
        }

        @Override
        public int hashCode() {
            return Objects.hash(taskId, stageId);
        }
    }

    /** Stage input: explicit strings or local references. */
    public static final class Input {
        private final List<String> strings;
        private final List<Ref> refs;

        private Input(List<String> strings, List<Ref> refs) {
            this.strings = strings;
            this.refs = refs;
        }

        public static Input inline(List<String> strings) {
            return new Input(new ArrayList<>(strings), null);
        }

        public static Input refs(List<Ref> refs) {
            return new Input(null, new ArrayList<>(refs));
        }

        public boolean isRefs() {
            return refs != null;
        }

        public List<String> strings() {
            return strings == null ? null : new ArrayList<>(strings);
        }

        public List<Ref> refs() {
            return refs == null ? null : new ArrayList<>(refs);
        }

        public void serialize(DataOutputStream out) throws IOException {
            out.writeBoolean(refs != null);
            if (refs != null) {
                out.writeInt(refs.size());
                for (Ref ref : refs) {
                    ref.serialize(out);
                }
            } else {
                out.writeInt(strings.size());
                for (String s : strings) {
                    out.writeUTF(s);
                }
            }
        }

        public static Input deserialize(DataInputStream in) throws IOException {
            boolean isRefs = in.readBoolean();
            int n = in.readInt();
            if (n < 0) throw new IOException("invalid input size: " + n);

            if (isRefs) {
                List<Ref> refs = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    refs.add(Ref.deserialize(in));
                }
                return new Input(null, refs);
            }

            List<String> strings = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                strings.add(in.readUTF());
            }
            return new Input(strings, null);
        }
    }

    /** RUN request payload. */
    public static final class Run {
        private final String agentHost;
        private final int agentPort;
        private final long taskId;
        private final int stageId;
        private final Input input;

        public Run(String agentHost, int agentPort, long taskId, int stageId, Input input) {
            this.agentHost = agentHost;
            this.agentPort = agentPort;
            this.taskId = taskId;
            this.stageId = stageId;
            this.input = input;
        }

        public String agentHost() { return agentHost; }
        public int agentPort() { return agentPort; }
        public long taskId() { return taskId; }
        public int stageId() { return stageId; }
        public Input input() { return input; }

        public void serialize(DataOutputStream out) throws IOException {
            out.writeUTF(agentHost);
            out.writeInt(agentPort);
            out.writeLong(taskId);
            out.writeInt(stageId);
            input.serialize(out);
        }

        public static Run deserialize(DataInputStream in) throws IOException {
            String agentHost = in.readUTF();
            int agentPort = in.readInt();
            long taskId = in.readLong();
            int stageId = in.readInt();
            Input input = Input.deserialize(in);
            return new Run(agentHost, agentPort, taskId, stageId, input);
        }
    }

    public static void writeOk(DataOutputStream out) throws IOException {
        out.writeInt(OK);
    }

    public static void writeError(DataOutputStream out, String message) throws IOException {
        out.writeInt(ERROR);
        out.writeUTF(message == null ? "error" : message);
    }

    public static void checkOk(DataInputStream in) throws IOException {
        int status = in.readInt();
        if (status == ERROR) {
            throw new IOException(in.readUTF());
        }
        if (status != OK) {
            throw new IOException("unexpected reply from local node: " + status);
        }
    }

    public static void writeStrings(DataOutputStream out, List<String> strings) throws IOException {
        out.writeInt(strings.size());
        for (String s : strings) {
            out.writeUTF(s);
        }
    }

    public static List<String> readStrings(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0) throw new IOException("invalid number of strings: " + n);
        List<String> strings = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            strings.add(in.readUTF());
        }
        return strings;
    }
}
