import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import sd.client.ClientLibrary;
import sd.client.NotificationListener;
import sd.common.Graph;
import sd.common.NodeProtocol;

/** Functional tests for the LocalNode (functionality 8). Run from the project root. */
public class NodeTest {
    private static final ReentrantLock PROCESS_LOCK = new ReentrantLock();
    private static final List<Process> PROCESSES = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        new File("logs").mkdirs();
        Runtime.getRuntime().addShutdownHook(new Thread(NodeTest::stopAll));

        try {
            runMainScenario();
            runTokenScenario();
            runDisconnectScenario();
            runNodeDownScenario();
            System.out.println();
            System.out.println("ALL NODE TESTS PASSED");
        } finally {
            stopAll();
        }
    }

    // ---- main scenario: refs, fallback, cleanup, removal ----

    private static void runMainScenario() throws Exception {
        System.out.println("== main scenario: same node, cross node, fallback, cleanup ==");
        int serverPort = freePort();
        int node1 = freePort();
        int node2 = freePort();
        int aPort = freePort();
        int bPort = freePort();
        int cPort = freePort();
        int dPort = freePort();

        startProcess("main-server", "sd.server.Server", "" + serverPort, "1", "1000000", "1000000");
        startProcess("main-node1", "sd.node.LocalNode", "" + node1);
        startProcess("main-node2", "sd.node.LocalNode", "" + node2);
        startProcess("main-agent-a", "BenchAgent", "A", "" + aPort, "2", "0");
        startProcess("main-agent-b", "BenchAgent", "B", "" + bPort, "2", "0");
        startProcess("main-agent-c", "BenchAgent", "C", "" + cPort, "2", "0");
        startProcess("main-agent-d", "BenchAgent", "D", "" + dPort, "1", "0");
        awaitPort(serverPort);
        awaitPort(node1);
        awaitPort(node2);
        awaitPort(aPort);
        awaitPort(bPort);
        awaitPort(cPort);
        awaitPort(dPort);

        try (ClientLibrary admin = new ClientLibrary("localhost", serverPort);
             ClientLibrary user = new ClientLibrary("localhost", serverPort)) {
            admin.login("admin", "admin");

            int aId = admin.addAgent("A", "localhost", aPort, 2, "localhost", node1);
            int bId = admin.addAgent("B", "localhost", bPort, 2, "localhost", node1);
            int cId = admin.addAgent("C", "localhost", cPort, 2, "localhost", node2);
            int dId = admin.addAgent("D", "localhost", dPort, 1);

            user.register("alice", "pw", "SD");
            user.login("alice", "pw");

            int submitted = 0;

            check("single stage via node",
                    user.submit(graph("A", null), Arrays.asList("x")),
                    Arrays.asList("x->A"));
            submitted++;

            String big = "x".repeat(20000);
            check("large payload same node",
                    user.submit(graph("A B", "1-2"), Arrays.asList(big)),
                    Arrays.asList(big + "->A->B"));
            submitted++;

            check("chain same node with refs",
                    user.submit(graph("A B", "1-2"), Arrays.asList("hello")),
                    Arrays.asList("hello->A->B"));
            submitted++;

            check("chain cross node fallback",
                    user.submit(graph("A C", "1-2"), Arrays.asList("hi")),
                    Arrays.asList("hi->A->C"));
            submitted++;

            check("fan-out/fan-in same node",
                    user.submit(graph("A B B A", "1-2 1-3 2-4 3-4"), Arrays.asList("v")),
                    Arrays.asList("v->A->B->A", "v->A->B->A"));
            submitted++;

            check("mixed fan-in",
                    user.submit(graph("A B C A", "1-2 1-3 2-4 3-4"), Arrays.asList("w")),
                    Arrays.asList("w->A->B->A", "w->A->C->A"));
            submitted++;

            check("direct then node",
                    user.submit(graph("D A", "1-2"), Arrays.asList("z")),
                    Arrays.asList("z->D->A"));
            submitted++;

            check("node then direct",
                    user.submit(graph("A D", "1-2"), Arrays.asList("q")),
                    Arrays.asList("q->A->D"));
            submitted++;

            check("empty input via node",
                    user.submit(graph("A", null), Arrays.asList()),
                    Arrays.asList());
            submitted++;

            submitted += runConcurrentClients(serverPort, node1);

            checkNodeEmpty("node 1", node1, submitted);
            checkNodeEmpty("node 2", node2, submitted);

            admin.removeAgent(aId);
            admin.removeAgent(bId);
            admin.removeAgent(cId);
            admin.removeAgent(dId);
            if (!admin.getSystemStatus().agents.isEmpty()) {
                throw new IOException("agents remain registered after removal");
            }
            System.out.println("OK removal of node-backed agents");
        }
    }

    private static int runConcurrentClients(int serverPort, int node) throws Exception {
        int clients = 6;
        int perClient = 5;
        List<ClientLibrary> connections = new ArrayList<>();
        List<Thread> threads = new ArrayList<>();
        Throwable[] failures = new Throwable[clients];

        try {
            for (int i = 0; i < clients; i++) {
                ClientLibrary c = new ClientLibrary("localhost", serverPort);
                connections.add(c);
                String name = "conc" + i;
                c.register(name, "pw", "SD");
                c.login(name, "pw");
            }

            Graph graph = graph("A B", "1-2");
            for (int i = 0; i < clients; i++) {
                final int index = i;
                final ClientLibrary c = connections.get(i);
                final String name = "conc" + i;
                Thread t = new Thread(() -> {
                    try {
                        for (int j = 0; j < perClient; j++) {
                            String input = name + "-" + j + "-" + "p".repeat(1000);
                            List<String> got = c.submit(graph, Arrays.asList(input));
                            List<String> want = Arrays.asList(input + "->A->B");
                            Collections.sort(got);
                            if (!got.equals(want)) {
                                throw new IOException("client " + index + " wrong reply: " + got);
                            }
                        }
                    } catch (Throwable e) {
                        failures[index] = e;
                    }
                });
                threads.add(t);
                t.start();
            }
            for (Thread t : threads) {
                t.join(30_000);
                if (t.isAlive()) throw new IOException("concurrent client did not finish");
            }
            for (Throwable failure : failures) {
                if (failure != null) throw new IOException("concurrent client failed", failure);
            }
            System.out.println("OK concurrent clients on same node");
            return clients * perClient;
        } finally {
            for (ClientLibrary c : connections) {
                try {
                    c.close();
                } catch (IOException ignored) {}
            }
        }
    }

    // ---- token blocking/resume with refs ----

    private static void runTokenScenario() throws Exception {
        System.out.println();
        System.out.println("== token scenario: blocked stage resumes with local refs ==");
        int serverPort = freePort();
        int node = freePort();
        int aPort = freePort();
        int bPort = freePort();

        startProcess("tokens-server", "sd.server.Server", "" + serverPort, "1", "1", "1");
        startProcess("tokens-node", "sd.node.LocalNode", "" + node);
        startProcess("tokens-agent-a", "BenchAgent", "A", "" + aPort, "1", "0");
        startProcess("tokens-agent-b", "BenchAgent", "B", "" + bPort, "1", "0");
        awaitPort(serverPort);
        awaitPort(node);
        awaitPort(aPort);
        awaitPort(bPort);

        ReentrantLock lock = new ReentrantLock();
        Condition changed = lock.newCondition();
        boolean[] blocked = new boolean[1];
        boolean[] resumed = new boolean[1];
        NotificationListener listener = new NotificationListener() {
            @Override
            public void onTaskBlocked(int tag) {
                lock.lock();
                try {
                    blocked[0] = true;
                    changed.signalAll();
                } finally {
                    lock.unlock();
                }
            }

            @Override
            public void onTaskResumed(int tag) {
                lock.lock();
                try {
                    resumed[0] = true;
                    changed.signalAll();
                } finally {
                    lock.unlock();
                }
            }
        };

        try (ClientLibrary admin = new ClientLibrary("localhost", serverPort);
             ClientLibrary user = new ClientLibrary("localhost", serverPort, listener)) {
            admin.login("admin", "admin");
            admin.addAgent("A", "localhost", aPort, 1, "localhost", node);
            admin.addAgent("B", "localhost", bPort, 1, "localhost", node);

            user.register("tokenuser", "pw", "SD");
            user.login("tokenuser", "pw");

            List<List<String>> result = new ArrayList<>();
            Throwable[] failure = new Throwable[1];
            Thread task = new Thread(() -> {
                try {
                    result.add(user.submit(graph("A B", "1-2"), Arrays.asList("tok")));
                } catch (Throwable e) {
                    failure[0] = e;
                }
            });
            task.start();

            awaitFlag(lock, changed, blocked, 5_000, "blocked notification");
            admin.newWindow(false, "tokenuser");
            admin.newWindow(true, "SD");
            awaitFlag(lock, changed, resumed, 5_000, "resumed notification");

            task.join(5_000);
            if (task.isAlive()) throw new IOException("token task did not finish");
            if (failure[0] != null) throw new IOException("token task failed", failure[0]);
            if (result.isEmpty()) throw new IOException("token task returned no result");
            check("resumed task result", result.get(0), Arrays.asList("tok->A->B"));
        }
    }

    private static void awaitFlag(ReentrantLock lock, Condition condition, boolean[] flag,
                                  long millis, String what) throws Exception {
        long deadline = System.currentTimeMillis() + millis;
        lock.lock();
        try {
            while (!flag[0]) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) throw new IOException("timed out waiting for " + what);
                condition.awaitNanos(left * 1_000_000L);
            }
        } finally {
            lock.unlock();
        }
    }

    // ---- disconnect cleanup and late result discard ----

    private static void runDisconnectScenario() throws Exception {
        System.out.println();
        System.out.println("== disconnect scenario: DROP discards late result ==");
        int serverPort = freePort();
        int node = freePort();
        int aPort = freePort();

        startProcess("disconnect-server", "sd.server.Server", "" + serverPort, "1", "1000000", "1000000");
        startProcess("disconnect-node", "sd.node.LocalNode", "" + node);
        startProcess("disconnect-agent-a", "BenchAgent", "A", "" + aPort, "1", "1000");
        awaitPort(serverPort);
        awaitPort(node);
        awaitPort(aPort);

        try (ClientLibrary admin = new ClientLibrary("localhost", serverPort);
             ClientLibrary user = new ClientLibrary("localhost", serverPort)) {
            admin.login("admin", "admin");
            admin.addAgent("A", "localhost", aPort, 1, "localhost", node);
            user.register("bob", "pw", "SD");
            user.login("bob", "pw");

            Thread task = new Thread(() -> {
                try {
                    user.submit(graph("A", null), Arrays.asList("late"));
                } catch (IOException ignored) {
                    // expected: the client connection is closed while the RPC is running
                }
            });
            task.start();
            Thread.sleep(250);
            user.close();
            task.join(5_000);
            if (task.isAlive()) throw new IOException("disconnect submit thread did not finish");
        }

        // BenchAgent takes 1 s; give it time to finish and be discarded by LocalNode.
        Thread.sleep(1_500);
        if (nodeHasData(node, 1, 1)) {
            throw new IOException("late result was kept by the LocalNode after DROP");
        }
        System.out.println("OK late result discarded after DROP");
    }

    // ---- node unavailable ----

    private static void runNodeDownScenario() throws Exception {
        System.out.println();
        System.out.println("== failure scenario: LocalNode unavailable ==");
        int serverPort = freePort();
        int node = freePort();
        int aPort = freePort();

        startProcess("down-server", "sd.server.Server", "" + serverPort, "1", "1000000", "1000000");
        Process nodeProcess = startProcess("down-node", "sd.node.LocalNode", "" + node);
        startProcess("down-agent-a", "BenchAgent", "A", "" + aPort, "1", "0");
        awaitPort(serverPort);
        awaitPort(node);
        awaitPort(aPort);

        try (ClientLibrary admin = new ClientLibrary("localhost", serverPort);
             ClientLibrary user = new ClientLibrary("localhost", serverPort)) {
            admin.login("admin", "admin");
            admin.addAgent("A", "localhost", aPort, 1, "localhost", node);
            user.register("downuser", "pw", "SD");
            user.login("downuser", "pw");

            nodeProcess.destroyForcibly();
            nodeProcess.waitFor();

            Throwable[] failure = new Throwable[1];
            Thread task = new Thread(() -> {
                try {
                    user.submit(graph("A", null), Arrays.asList("x"));
                } catch (Throwable e) {
                    failure[0] = e;
                }
            });
            task.start();
            task.join(5_000);
            if (task.isAlive()) throw new IOException("task hung when LocalNode was down");
            if (!(failure[0] instanceof IOException)) {
                throw new IOException("expected an error when LocalNode is down, got: " + failure[0]);
            }
        }
        System.out.println("OK task fails when LocalNode is unavailable");
    }

    // ---- checks and node inspection ----

    private static void check(String name, List<String> got, List<String> expected) throws IOException {
        List<String> actual = new ArrayList<>(got);
        List<String> want = new ArrayList<>(expected);
        actual.sort(null);
        want.sort(null);
        if (!actual.equals(want)) {
            throw new IOException(name + ": expected " + want + ", received " + actual);
        }
        System.out.println("OK " + name);
    }

    private static void checkNodeEmpty(String name, int nodePort, int taskCount) throws IOException {
        for (long taskId = 1; taskId <= taskCount; taskId++) {
            for (int stageId = 1; stageId <= 4; stageId++) {
                if (nodeHasData(nodePort, taskId, stageId)) {
                    throw new IOException(name + " still has data for " + taskId + ":" + stageId);
                }
            }
        }
        System.out.println("OK " + name + " is empty after all tasks finished");
    }

    private static boolean nodeHasData(int nodePort, long taskId, int stageId) throws IOException {
        try (Socket socket = new Socket("localhost", nodePort)) {
            DataInputStream in = new DataInputStream(socket.getInputStream());
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.writeInt(NodeProtocol.FETCH);
            out.writeLong(taskId);
            out.writeInt(stageId);
            out.flush();

            int status = in.readInt();
            if (status == NodeProtocol.OK) return true;
            if (status == NodeProtocol.ERROR) return false;
            throw new IOException("unexpected LocalNode status: " + status);
        }
    }

    // ---- graph and process helpers ----

    private static Graph graph(String types, String edges) {
        Graph g = new Graph();
        int id = 1;
        for (String type : types.split(" ")) {
            g.addNode(id++, type);
        }
        if (edges != null && !edges.isBlank()) {
            for (String edge : edges.split(" ")) {
                String[] ends = edge.split("-");
                g.addEdge(Integer.parseInt(ends[0]), Integer.parseInt(ends[1]));
            }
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
                .redirectOutput(new File("logs/nodetest-" + name + ".log"))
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
        throw new IOException("nothing is listening on port " + port + "; see logs/nodetest-*.log");
    }
}
