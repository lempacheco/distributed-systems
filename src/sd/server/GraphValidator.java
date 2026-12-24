package sd.server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;

import sd.common.Graph;

public class GraphValidator {
    private final AgentRegistry registry;

    public GraphValidator(AgentRegistry registry) {
        this.registry = registry;
    }

    public void validate(Graph graph) {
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

        if (hasCycle(graph)) {
            throw new IllegalArgumentException("graph has a cycle");
        }

        for (int id : graph.getNodes()) {
            String type = graph.getType(id);
            if (!registry.hasType(type)) {
                throw new IllegalArgumentException("no agents of type " + type);
            }
        }
    }

    private static boolean hasCycle(Graph g){
        Map<Integer, Integer> missing = new HashMap<>(); 
        Queue<Integer> ready = new ArrayDeque<>(); 

        for (int id : g.getNodes()) {
            missing.put(id, g.getInputCount(id)); 
            if (g.getInputCount(id) == 0) {
                ready.add(id); 
            }
        }

        int done = 0; 
        while(!ready.isEmpty()) {
            int id = ready.poll();
            done++;
            for(int next : g.getSuccessors(id)) {
                int left = missing.get(next) - 1; 
                missing.put(next, left);
                if(left == 0) {
                    ready.add(next); 
                } 
            }
        }
        return done < missing.size(); 
    }
}
