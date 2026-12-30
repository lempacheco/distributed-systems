package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Graph {
    private final Map<Integer, String> types = new HashMap<>();             // stage id -> agent type
    private final Map<Integer, List<Integer>> successors = new HashMap<>(); // stage id -> stages that depend on it
    private final Map<Integer, Integer> inputCounts = new HashMap<>();      // stage id -> number of predecessors

    public Graph() {}

    public Graph(Graph g) {
        for (int id : g.getNodes())
            addNode(id, g.getType(id));
        for (int id : getNodes())
            for (int to : g.getSuccessors(id))
                addEdge(id, to);
    }

    public void addNode(int id, String type) {
        if (types.containsKey(id)) {
            throw new IllegalArgumentException("duplicate stage id: " + id);
        }
        types.put(id, type); 
        successors.put(id, new ArrayList<>());
        inputCounts.put(id, 0);
    }

    public void addEdge(int from, int to) {
        if (!types.containsKey(from) || !types.containsKey(to)) {
            throw new IllegalArgumentException("edge with unknown stage: " + from + " -> " + to);
        }
        if (successors.get(from).contains(to)) {
            throw new IllegalArgumentException("duplicate edge: " + from + " -> " + to);
        }
        successors.get(from).add(to);
        inputCounts.put(to, inputCounts.get(to) + 1);
    }

    // queries

    public List<Integer> getNodes() {
        return new ArrayList<>(types.keySet());
    }

    public String getType(int id) {
        return types.get(id);
    }

    public List<Integer> getSuccessors(int id) {
        return new ArrayList<>(successors.get(id));
    }

    public int getInputCount(int id) {
        return inputCounts.get(id);
    }

    // stages without predecessors
    public List<Integer> getEntries() {
        List<Integer> result = new ArrayList<>();
        for (int id : types.keySet()) {
            if (inputCounts.get(id) == 0) {
                result.add(id);
            }
        }
        return result;
    }

    // stages without successors
    public List<Integer> getExits() {
        List<Integer> result = new ArrayList<>();
        for (int id : types.keySet()) {
            if (successors.get(id).isEmpty()) {
                result.add(id);
            }
        }
        return result;
    }

    // serialization

    public void serialize(DataOutputStream out) throws IOException {
        out.writeInt(types.size());
        for (int id : types.keySet()) {
            out.writeInt(id); 
            out.writeUTF(types.get(id));
        }
        for (int id : types.keySet()) {
            List<Integer> next = successors.get(id);
            out.writeInt(id);
            out.writeInt(next.size());
            for (int to : next) {
                out.writeInt(to);
            }
        }
    }

    public static Graph deserialize(DataInputStream in) throws IOException {
        Graph g = new Graph();
        try {
            int nodes = in.readInt();
            for (int i = 0; i < nodes; i++) {
                int id = in.readInt();
                String type = in.readUTF();
                g.addNode(id, type);
            }
            for (int i = 0; i < nodes; i++) {
                int from = in.readInt();
                int count = in.readInt();
                for (int j = 0; j < count; j++) {
                    g.addEdge(from, in.readInt());
                }
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("malformed graph: " + e.getMessage());
        }
        return g;
    }

    @Override
    public String toString() {
        return "types=" + types + " successors=" + successors;
    }

}
