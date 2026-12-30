package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;

public class Submission implements Message {
    private final Graph graph;
    private final StringList input;

    public Submission(Graph graph, List<String> input) {
        this.graph = new Graph(graph);
        this.input = new StringList(input);
    }

    public Graph graph() { return graph; }
    public List<String> input() { return new StringList(input); }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        graph.serialize(out);
        input.serialize(out);
    }

    public static Submission deserialize(DataInputStream in) throws IOException {
        Graph graph = Graph.deserialize(in);
        StringList input = StringList.deserialize(in);
        return new Submission(graph, input);
    }
}
