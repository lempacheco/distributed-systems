import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import sd.client.ClientLibrary;
import sd.common.Graph;

/**
 * Compares direct execution with LocalNode execution on the same chain with a large payload.
 * Run from the project root: java -cp out NodeBenchmark [payload_chars_per_string]
 */
public class NodeBenchmark {
    private static final int ITERATIONS = 100;
    private static final int WARMUP = 10;
    private static final int STRINGS = 4;
    private static final int SLOTS = 4;

    private static final ReentrantLock PROCESS_LOCK = new ReentrantLock();
    private static final List<Process> PROCESSES = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        int payloadChars = args.length > 0 ? Integer.parseInt(args[0]) : 8192;
        if (payloadChars < 1 || payloadChars > 60000) {
            System.err.println("payload chars must be between 1 and 60000");
            System.exit(2);
        }
        new File("logs").mkdirs();
        Runtime.getRuntime().addShutdownHook(new Thread(NodeBenchmark::stopAll));

        int serverPort = freePort();
        int node1 = freePort();
        int node2 = freePort();
        int aPort = freePort();
        int bPort = freePort();

        startProcess("bench-node-server", "sd.server.Server", "" + serverPort, "1", "1000000000", "1000000000");
        startProcess("bench-node1", "sd.node.LocalNode", "" + node1);
        startProcess("bench-node2", "sd.node.LocalNode", "" + node2);
        startProcess("bench-agent-a", "BenchAgent", "A", "" + aPort, "" + SLOTS, "0");
        startProcess("bench-agent-b", "BenchAgent", "B", "" + bPort, "" + SLOTS, "0");
        awaitPort(serverPort);
        awaitPort(node1);
        awaitPort(node2);
        awaitPort(aPort);
        awaitPort(bPort);

        Graph chain = graph("A B A B", "1-2 2-3 3-4");
        List<String> payload = new ArrayList<>();
        for (int i = 0; i < STRINGS; i++) {
            String prefix = "s" + i + "-";
            payload.add(prefix + "x".repeat(payloadChars - prefix.length()));
        }
        List<String> expected = new ArrayList<>();
        for (String s : payload) {
            expected.add(s + "->A->B->A->B");
        }

        System.out.println("Workload: chain A -> B -> A -> B, " + STRINGS + " strings x "
                + payloadChars + " chars, " + ITERATIONS + " iterations");
        System.out.printf("%-18s %12s %12s %12s%n", "config", "median(ms)", "p95(ms)", "ops/s");

        try (ClientLibrary admin = new ClientLibrary("localhost", serverPort);
             ClientLibrary user = new ClientLibrary("localhost", serverPort)) {
            admin.login("admin", "admin");
            user.register("benchuser", "pw", "SD");
            user.login("benchuser", "pw");

            measure("direct", admin, user, aPort, bPort, -1, -1, chain, payload, expected);
            measure("node-same-node", admin, user, aPort, bPort, node1, node1, chain, payload, expected);
            measure("node-cross-node", admin, user, aPort, bPort, node1, node2, chain, payload, expected);
        } finally {
            stopAll();
        }
    }

    private static void measure(String name, ClientLibrary admin, ClientLibrary user,
                                int aPort, int bPort, int nodeA, int nodeB,
                                Graph graph, List<String> payload, List<String> expected) throws Exception {
        int aId = nodeA < 0
                ? admin.addAgent("A", "localhost", aPort, SLOTS)
                : admin.addAgent("A", "localhost", aPort, SLOTS, "localhost", nodeA);
        int bId = nodeB < 0
                ? admin.addAgent("B", "localhost", bPort, SLOTS)
                : admin.addAgent("B", "localhost", bPort, SLOTS, "localhost", nodeB);

        try {
            for (int i = 0; i < WARMUP; i++) {
                checkReply(user.submit(graph, payload), expected);
            }

            long[] latencies = new long[ITERATIONS];
            long totalNanos = 0;
            for (int i = 0; i < ITERATIONS; i++) {
                long start = System.nanoTime();
                List<String> reply = user.submit(graph, payload);
                long end = System.nanoTime();
                latencies[i] = end - start;
                totalNanos += end - start;
                checkReply(reply, expected);
            }

            Arrays.sort(latencies);
            double medianMs = latencies[ITERATIONS / 2] / 1e6;
            int p95Rank = (int) Math.ceil(ITERATIONS * 0.95);
            double p95Ms = latencies[p95Rank - 1] / 1e6;
            double opsPerSecond = ITERATIONS * 1e9 / totalNanos;
            System.out.printf("%-18s %12.3f %12.3f %12.1f%n", name, medianMs, p95Ms, opsPerSecond);
        } finally {
            admin.removeAgent(aId);
            admin.removeAgent(bId);
        }
    }

    private static void checkReply(List<String> got, List<String> expected) throws IOException {
        List<String> actual = new ArrayList<>(got);
        List<String> want = new ArrayList<>(expected);
        actual.sort(null);
        want.sort(null);
        if (!actual.equals(want)) {
            throw new IOException("wrong reply: expected " + want.size() + " strings, received " + actual.size());
        }
    }

    private static Graph graph(String types, String edges) {
        Graph g = new Graph();
        int id = 1;
        for (String type : types.split(" ")) {
            g.addNode(id++, type);
        }
        for (String edge : edges.split(" ")) {
            String[] ends = edge.split("-");
            g.addEdge(Integer.parseInt(ends[0]), Integer.parseInt(ends[1]));
        }
        return g;
    }

    private static Process startProcess(String name, String... args) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(System.getProperty("java.home") + "/bin/java");
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.addAll(Arrays.asList(args));
        Process p = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(new File("logs/" + name + ".log"))
                .start();
        PROCESS_LOCK.lock();
        try {
            PROCESSES.add(p);
        } finally {
            PROCESS_LOCK.unlock();
        }
        return p;
    }

    private static void stopAll() {
        PROCESS_LOCK.lock();
        try {
            for (Process p : PROCESSES) {
                p.destroyForcibly();
            }
        } finally {
            PROCESS_LOCK.unlock();
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    private static void awaitPort(int port) throws Exception {
        for (int i = 0; i < 100; i++) {
            try {
                new Socket("localhost", port).close();
                return;
            } catch (IOException e) {
                Thread.sleep(100);
            }
        }
        throw new IOException("nothing is listening on port " + port + "; see logs/bench-*.log");
    }
}
