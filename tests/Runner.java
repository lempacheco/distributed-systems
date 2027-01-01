import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import sd.client.ClientLibrary;
import sd.common.ClientStatus;
import sd.common.Graph;
import sd.common.Login;
import sd.common.MessageType;
import sd.common.Registration;
import sd.common.Submission;
import sd.common.SystemStatus;
import sd.common.TaggedConnection;

/**
 * Performance tests. The server and the agents must already be running (see tests/README.md).
 * Load is closed-loop: each client submits its next task only after receiving the previous reply.
 */
public class Runner {
    private static final int SLOTS = 4;          // N of every agent
    private static final int REPETITIONS = 3;
    private static final int QUICK_DIVISOR = 20;
    private static final int MIN_TOKENS = 1_000_000;
    private static final String HEADER =
            "machine,test,config,repetition,clients,tasks,median_ms,p95_ms,throughput_tasks_s";

    private static final String[] TYPES = {"A", "B", "C"};
    private static final int FAST_BASE_PORT = 9001;  // agent.jar:  A 9001, B 9002, C 9003
    private static final int SLOW_BASE_PORT = 9101;  // SlowAgent:  A 9101, B 9102, C 9103

    private static final Graph DIAMOND = graph("A B C A", "1-2 1-3 2-4 3-4");
    private static final Graph CHAIN = graph("A B C A B C", "1-2 2-3 3-4 4-5 5-6");
    private static final Graph WIDE = graph("A B B C C A", "1-2 1-3 1-4 1-5 2-6 3-6 4-6 5-6");

    private final String machine;
    private final boolean quick;
    private final String host;
    private final int port;
    private final String runId = "bench" + System.currentTimeMillis(); // user names unique to this run
    private int nextUser = 1;

    public Runner(String machine, boolean quick, String host, int port) {
        this.machine = machine;
        this.quick = quick;
        this.host = host;
        this.port = port;
    }

    public static void main(String[] args) throws Exception {
        List<String> plain = new ArrayList<>(Arrays.asList(args));
        boolean quick = plain.remove("--quick");
        if (plain.isEmpty() || plain.size() > 3 || !plain.get(0).matches("[A-Za-z0-9_-]+")) {
            System.err.println("Usage: java Runner <machine> [host] [port] [--quick]");
            System.err.println("  <machine>: name for the results file (letters, digits, '-' and '_')");
            System.exit(1);
        }
        String host = plain.size() > 1 ? plain.get(1) : "localhost";
        int port = plain.size() > 2 ? Integer.parseInt(plain.get(2)) : 12345;
        new Runner(plain.get(0), quick, host, port).menu();
    }

    private void menu() throws IOException {
        BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in));
        while (true) {
            System.out.println();
            System.out.println("1) Scalability  (agent.jar on ports 9001-9003)");
            System.out.println("2) Workload     (SlowAgent on ports 9101-9103)");
            System.out.println("3) Robustness   (agent.jar on ports 9001-9003)");
            System.out.println("0) Exit");
            System.out.print("> ");
            String line = stdin.readLine();
            if (line == null || line.trim().equals("0")) {
                return;
            }
            try {
                switch (line.trim()) {
                    case "1": runTest("scalability", FAST_BASE_PORT); break;
                    case "2": runTest("workload", SLOW_BASE_PORT); break;
                    case "3": runTest("robustness", FAST_BASE_PORT); break;
                    default: System.out.println("Invalid option");
                }
            } catch (IOException | InterruptedException e) {
                System.out.println("TEST FAILED, nothing saved: " + e.getMessage());
            }
        }
    }

    // ---- tests ----

    private void runTest(String test, int basePort) throws IOException, InterruptedException {
        List<String> rows = new ArrayList<>();
        try (ClientLibrary admin = new ClientLibrary(host, port)) {
            admin.login("admin", "admin");
            checkServer(admin);

            List<Integer> agents = new ArrayList<>();
            try {
                for (int i = 0; i < TYPES.length; i++) {
                    agents.add(admin.addAgent(TYPES[i], "localhost", basePort + i, SLOTS));
                }
                warmUpServer(test.equals("workload") ? 200 : 5000);
                System.out.println("config       rep  median(ms)     p95(ms)   tasks/s");
                switch (test) {
                    case "scalability": scalability(rows); break;
                    case "workload": workload(rows); break;
                    default: robustness(rows, admin); break;
                }
            } finally {
                for (int id : agents) {
                    try {
                        admin.removeAgent(id);
                    } catch (IOException e) {
                        System.out.println("Could not remove agent " + id + ": " + e.getMessage());
                    }
                }
            }
        }
        save(test, rows);
    }

    private void scalability(List<String> rows) throws IOException, InterruptedException {
        for (int clients : new int[] {1, 10, 50, 100}) {
            measure(rows, "scalability", "" + clients, clients, scaled(2000), DIAMOND);
        }
    }

    private void workload(List<String> rows) throws IOException, InterruptedException {
        measure(rows, "workload", "chain", 10, scaled(500), CHAIN);
        measure(rows, "workload", "wide", 10, scaled(500), WIDE);
    }

    private void robustness(List<String> rows, ClientLibrary admin) throws IOException, InterruptedException {
        for (int count : new int[] {0, 1, 5, 10}) {
            List<SilentClient> silent = new ArrayList<>();
            List<Thread> threads = new ArrayList<>();
            try {
                for (int i = 0; i < count; i++) {
                    SilentClient c = new SilentClient(host, port, newUser(), runId);
                    silent.add(c);
                    Thread t = new Thread(c);
                    threads.add(t);
                    t.start();
                }
                if (count > 0) {
                    awaitStalled(silent, admin);
                }
                measure(rows, "robustness", "" + count, 1, scaled(500), DIAMOND);
                for (SilentClient c : silent) {
                    if (c.hasStopped()) {
                        throw new IOException("a silent client lost its connection during the measurement");
                    }
                }
            } finally {
                for (SilentClient c : silent) {
                    c.close(); // also unblocks a thread stuck in send()
                }
                for (Thread t : threads) {
                    t.join();
                }
            }
        }
    }

    /** Waits until the server stopped reading from every silent client and their tasks left the agents. */
    private void awaitStalled(List<SilentClient> silent, ClientLibrary admin)
            throws IOException, InterruptedException {
        int previous = -1;
        int quiet = 0;
        for (int second = 0; second < 120; second++) {
            Thread.sleep(1000);
            int sent = 0;
            for (SilentClient c : silent) {
                if (c.hasStopped()) {
                    throw new IOException("a silent client lost its connection");
                }
                sent += c.getSent();
            }
            quiet = sent == previous && isIdle(admin.getSystemStatus()) ? quiet + 1 : 0;
            if (quiet == 2) {
                System.out.println("(" + silent.size() + " silent client(s) stalled after " + sent + " submissions, accepted or rejected)");
                return;
            }
            previous = sent;
        }
        throw new IOException("the silent clients did not stall within 120 s");
    }

    private static boolean isIdle(SystemStatus status) {
        for (SystemStatus.AgentInfo a : status.agents) {
            if (a.active > 0) return false;
        }
        for (int queued : status.queued.values()) {
            if (queued > 0) return false;
        }
        return true;
    }

    // ---- measurement ----

    /** Lets the JVMs compile the hot code, so that the first configuration is not measured cold. */
    private void warmUpServer(int tasks) throws IOException, InterruptedException {
        System.out.println("Warming up...");
        List<ClientLibrary> connections = new ArrayList<>();
        try {
            openClients(connections, 10);
            runClients(connections, tasks, DIAMOND, "warmup");
        } finally {
            closeAll(connections);
        }
    }

    private void openClients(List<ClientLibrary> connections, int count) throws IOException {
        for (int i = 0; i < count; i++) {
            ClientLibrary c = new ClientLibrary(host, port);
            connections.add(c);
            String user = newUser();
            c.register(user, "pw", runId);
            c.login(user, "pw");
        }
    }

    private static void closeAll(List<ClientLibrary> connections) throws IOException {
        for (ClientLibrary c : connections) {
            c.close();
        }
    }

    private void measure(List<String> rows, String test, String config, int clients, int tasks, Graph graph)
            throws IOException, InterruptedException {
        List<ClientLibrary> connections = new ArrayList<>();
        try {
            openClients(connections, clients);

            // warm-up: same load, not recorded, replies still checked
            runClients(connections, tasks, graph, "warmup");

            for (int rep = 1; rep <= REPETITIONS; rep++) {
                Result r = runClients(connections, tasks, graph, "rep" + rep);
                double median = percentile(r.latencies, 50);
                double p95 = percentile(r.latencies, 95);
                System.out.println(pad(config, -10) + pad("" + rep, 6) + pad("" + median, 12)
                        + pad("" + p95, 12) + pad("" + r.throughput, 10));
                rows.add(machine + "," + test + "," + config + "," + rep + "," + clients + "," + tasks
                        + "," + median + "," + p95 + "," + r.throughput);
            }
        } finally {
            closeAll(connections);
        }
    }

    private static class Result {
        final long[] latencies; // sorted, in ns
        final double throughput;

        Result(long[] latencies, double throughput) {
            this.latencies = latencies;
            this.throughput = throughput;
        }
    }

    /** One thread per connection; the tasks are divided among them. */
    private static Result runClients(List<ClientLibrary> connections, int tasks, Graph graph, String label)
            throws IOException, InterruptedException {
        int n = connections.size();
        List<Client> clients = new ArrayList<>();
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int share = tasks / n + (i < tasks % n ? 1 : 0);
            Client c = new Client(connections.get(i), graph, label + "-c" + i, share);
            clients.add(c);
            threads.add(new Thread(c));
        }

        long start = System.nanoTime();
        for (Thread t : threads) {
            t.start();
        }
        for (Thread t : threads) {
            t.join();
        }
        long elapsed = System.nanoTime() - start;

        // join() makes everything the client threads wrote visible here
        long[] all = new long[tasks];
        int next = 0;
        for (Client c : clients) {
            c.check();
            for (long latency : c.latencies) {
                all[next++] = latency;
            }
        }
        Arrays.sort(all);
        return new Result(all, round(tasks / (elapsed / 1e9)));
    }

    /** Submits its tasks one after the other; replies are checked after the measurement. */
    private static class Client implements Runnable {
        private final ClientLibrary connection;
        private final Graph graph;
        private final String name;
        private final List<List<String>> replies = new ArrayList<>();
        private final long[] latencies;
        private IOException failure;

        Client(ClientLibrary connection, Graph graph, String name, int tasks) {
            this.connection = connection;
            this.graph = graph;
            this.name = name;
            this.latencies = new long[tasks];
        }

        // unique per task, so a reply delivered to the wrong request is detected
        private List<String> input(int task) {
            return Arrays.asList(name + "-t" + task + "-x", name + "-t" + task + "-y");
        }

        @Override
        public void run() {
            try {
                for (int i = 0; i < latencies.length; i++) {
                    List<String> input = input(i);
                    long start = System.nanoTime();
                    List<String> reply = connection.submit(graph, input);
                    latencies[i] = System.nanoTime() - start;
                    replies.add(reply);
                }
            } catch (IOException e) {
                failure = e;
            }
        }

        void check() throws IOException {
            if (failure != null) {
                throw new IOException("client " + name + ": " + failure.getMessage(), failure);
            }
            for (int i = 0; i < latencies.length; i++) {
                List<String> expected = expectedOutput(graph, input(i));
                List<String> actual = new ArrayList<>(replies.get(i));
                expected.sort(null); // the order of the inputs of a stage is not defined
                actual.sort(null);
                if (!expected.equals(actual)) {
                    throw new IOException("wrong reply to " + name + "-t" + i
                            + ": expected " + expected + ", received " + actual);
                }
            }
        }
    }

    /** Submits without ever reading a reply, until its connection is closed. */
    private static class SilentClient implements Runnable {
        private static final int INPUT_CHARS = 20_000; // large replies fill the socket buffers quickly

        private final TaggedConnection connection;
        private final String user;
        private final String institution;
        private final ReentrantLock lock = new ReentrantLock();
        private int sent = 0;
        private boolean stopped = false;

        SilentClient(String host, int port, String user, String institution) throws IOException {
            this.connection = new TaggedConnection(new Socket(host, port));
            this.user = user;
            this.institution = institution;
        }

        @Override
        public void run() {
            List<String> input = Arrays.asList("x".repeat(INPUT_CHARS));
            try {
                // the server handles the frames of a session in order, so no reply is needed
                connection.send(1, MessageType.REGISTO, new Registration(user, "pw", institution));
                connection.send(2, MessageType.LOGIN, new Login(user, "pw"));
                for (int tag = 3; true; tag++) {
                    connection.send(tag, MessageType.SUBMETER, new Submission(DIAMOND, input));
                    lock.lock();
                    try {
                        sent++;
                    } finally {
                        lock.unlock();
                    }
                }
            } catch (IOException e) {
                // expected when close() is called at the end of the test
            } finally {
                lock.lock();
                try {
                    stopped = true;
                } finally {
                    lock.unlock();
                }
            }
        }

        int getSent() {
            lock.lock();
            try {
                return sent;
            } finally {
                lock.unlock();
            }
        }

        boolean hasStopped() {
            lock.lock();
            try {
                return stopped;
            } finally {
                lock.unlock();
            }
        }

        void close() throws IOException {
            connection.close();
        }
    }

    // ---- helpers ----

    private void checkServer(ClientLibrary admin) throws IOException {
        if (!admin.getSystemStatus().agents.isEmpty()) {
            throw new IOException("the server already has agents registered; remove them or restart the server");
        }
        ClientStatus limits = admin.getStatus();
        if (limits.userLimit < MIN_TOKENS || limits.instLimit < MIN_TOKENS) {
            throw new IOException("token limits too low, tasks would block; start the server with LC and LI >= "
                    + MIN_TOKENS);
        }
    }

    private String newUser() {
        return runId + "-" + nextUser++;
    }

    private int scaled(int tasks) {
        return quick ? tasks / QUICK_DIVISOR : tasks;
    }

    /** Graph with stages 1, 2, ... of the given types and "from-to" edges. */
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

    /** Runs the graph locally. Stage ids are already in topological order. */
    private static List<String> expectedOutput(Graph g, List<String> input) {
        Map<Integer, List<String>> inputs = new HashMap<>();
        List<String> output = new ArrayList<>();
        for (int id = 1; id <= g.getNodes().size(); id++) {
            output = new ArrayList<>();
            for (String s : id == 1 ? input : inputs.get(id)) {
                output.add(s + "->" + g.getType(id));
            }
            for (int next : g.getSuccessors(id)) {
                if (!inputs.containsKey(next)) {
                    inputs.put(next, new ArrayList<>());
                }
                inputs.get(next).addAll(output);
            }
        }
        return output;
    }

    /** Nearest-rank percentile, in ms. */
    private static double percentile(long[] sorted, int p) {
        int rank = (int) Math.ceil(sorted.length * p / 100.0);
        return round(sorted[rank - 1] / 1e6);
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }

    private static String pad(String s, int width) {
        String spaces = " ".repeat(Math.max(0, Math.abs(width) - s.length()));
        return width < 0 ? s + spaces : spaces + s;
    }

    /** Replaces the rows of this test in the machine's CSV and keeps the other tests. */
    private void save(String test, List<String> rows) throws IOException {
        File dir = new File(quick ? "tests/results/quick" : "tests/results");
        dir.mkdirs();
        File file = new File(dir, machine + ".csv");

        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        if (file.exists()) {
            try (BufferedReader in = new BufferedReader(new FileReader(file))) {
                in.readLine(); // header
                String line;
                while ((line = in.readLine()) != null) {
                    if (!line.split(",")[1].equals(test)) {
                        lines.add(line);
                    }
                }
            }
        }
        lines.addAll(rows);

        try (FileWriter out = new FileWriter(file)) {
            for (String line : lines) {
                out.write(line + "\n");
            }
        }
        System.out.println("Saved to " + file);
    }
}
