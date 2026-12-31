package sd.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import sd.common.Graph;
import sd.common.StringList;

public class GraphValidator {
    private final AgentRegistry registry;

    public GraphValidator(AgentRegistry registry) {
        this.registry = registry;
    }

    public void validate(Graph graph, List<String> input) {
        if (graph.getNodes().isEmpty()) {
            throw new IllegalArgumentException("graph has no stages");
        }

        int entries = graph.getEntries().size();
        if (entries != 1) {
            throw new IllegalArgumentException("graph must have one entry stage, found " + entries);
        }

        int exits = graph.getExits().size();
        if (exits != 1) {
            throw new IllegalArgumentException("graph must have one exit stage, found " + exits);
        }

        List<Integer> order = topologicalOrder(graph);
        if (order.size() < graph.getNodes().size()) {
            throw new IllegalArgumentException("graph has a cycle");
        }

        for (int id : graph.getNodes()) {
            String type = graph.getType(id);
            if (!registry.hasType(type)) {
                throw new IllegalArgumentException("no agents of type " + type);
            }
        }

        long longest = 0;
        for (String s : input) {
            longest = Math.max(longest, StringList.utfLength(s));
        }
        if (!input.isEmpty() && longest + longestSuffix(graph, order) > StringList.MAX_BYTES) {
            throw new IllegalArgumentException("input too long for this graph: a string would exceed "
                    + StringList.MAX_BYTES + " bytes");
        }
    }

    private static List<Integer> topologicalOrder(Graph g) {
        Map<Integer, Integer> missing = new HashMap<>();
        Queue<Integer> ready = new ArrayDeque<>();
        List<Integer> order = new ArrayList<>();

        for (int id : g.getNodes()) {
            missing.put(id, g.getInputCount(id));
            if (g.getInputCount(id) == 0) {
                ready.add(id);
            }
        }

        while (!ready.isEmpty()) {
            int id = ready.poll();
            order.add(id);
            for (int next : g.getSuccessors(id)) {
                int left = missing.get(next) - 1;
                missing.put(next, left);
                if (left == 0) {
                    ready.add(next);
                }
            }
        }
        return order;
    }

    private static long longestSuffix(Graph g, List<Integer> order) {
        Map<Integer, Long> before = new HashMap<>();
        long longest = 0;
        for (int id : order) {
            long after = before.getOrDefault(id, 0L) + StringList.utfLength("->" + g.getType(id));
            longest = Math.max(longest, after);
            for (int next : g.getSuccessors(id)) {
                before.put(next, Math.max(before.getOrDefault(next, 0L), after));
            }
        }
        return longest;
    }
}
