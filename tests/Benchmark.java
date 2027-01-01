import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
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
 * Performance tests. Starts the server and the agents, runs the three tests and stops everything.
 * Each client is a thread with its own connection and sends the next request only after receiving
 * the previous reply. One wrong reply or error invalidates the whole test.
 */
public class Benchmark {
    private static final int TOKEN_LIMIT = 1_000_000_000;
    private static final int SLOTS = 4; // N of each agent
    private static final int STALL_TIMEOUT = 120; // s
    private static final String HEADER = "machine,os,cpu,cores,ram_gb,java,commit,"
            + "test,config,operation,repetition,clients,agent_delay_ms,operations,throughput_per_s,median_ms,p95_ms";

    private static final Graph DIAMOND = graph("A B C A", "1-2 1-3 2-4 3-4");
    private static final Graph CHAIN = graph("A B C A B C", "1-2 2-3 3-4 4-5 5-6");
    private static final Graph WIDE = graph("A B B C C A", "1-2 1-3 1-4 1-5 2-6 3-6 4-6 5-6");

    private static final ReentrantLock PROCESS_LOCK = new ReentrantLock();
    private static final List<Process> PROCESSES = new ArrayList<>();

    private static class Config {
        final String name;
        final int clients;
        final Graph graph;
        int silentClients = 0;
        boolean withStatus = false; // one getStatus in each 10 requests

        Config(String name, int clients, Graph graph) {
            this.name = name;
            this.clients = clients;
            this.graph = graph;
        }
    }

    private final int warmupMillis;
    private final int measureMillis;
    private final int repetitions;
    private int serverPort;
    private int nextName = 1;

    private Benchmark(boolean quick) {
        this.warmupMillis = quick ? 500 : 3000;
        this.measureMillis = quick ? 1000 : 10_000;
        this.repetitions = quick ? 1 : 3;
    }

    public static void main(String[] args) throws Exception {
        List<String> names = new ArrayList<>(Arrays.asList(args));
        boolean quick = names.remove("--quick");
        if (names.size() != 1 || !names.get(0).matches("[A-Za-z0-9_-]+")) {
            System.err.println("Usage: java Benchmark <machine name> [--quick]");
            System.err.println("  the name can have letters, digits, '-' and '_'");
            System.exit(2);
        }
        String machine = names.get(0);
        new File("logs").mkdirs();
        Runtime.getRuntime().addShutdownHook(new Thread(Benchmark::stopAll)); // also on Ctrl+C

        String prefix = machineInfo(machine);
        List<String> rows = new ArrayList<>();
        boolean valid = new Benchmark(quick).runAll(rows);

        // incomplete or quick results never replace, or mix with, the real ones
        File dir = new File("tests/results/" + (quick ? "quick" : valid ? "" : "incomplete"));
        dir.mkdirs();
        File file = new File(dir, machine + ".csv");
        try (FileWriter out = new FileWriter(file)) {
            out.write(HEADER + "\n");
            for (String row : rows) {
                out.write(prefix + "," + row + "\n");
            }
        }
        System.out.println();
        System.out.println(valid ? "All tests valid." : "SOME TESTS ARE INVALID and were left out.");
        System.out.println("Saved to " + file);
        System.exit(valid ? 0 : 1);
    }

    // ---- tests ----

    /** Returns false if some test is invalid. Only the rows of valid tests are added. */
    private boolean runAll(List<String> rows) throws Exception {
        serverPort = freePort();
        startProcess("server", "sd.server.Server", "" + serverPort, "1", "" + TOKEN_LIMIT, "" + TOKEN_LIMIT);
        awaitPort(serverPort);

        List<Config> scalability = new ArrayList<>();
        for (int clients : new int[] {1, 5, 10, 25, 50, 100}) {
            scalability.add(new Config("" + clients, clients, DIAMOND));
        }

        Config mix = new Config("mix", 4, CHAIN); // same graph as "chain": only the status queries differ
        mix.withStatus = true;
        List<Config> workload = Arrays.asList(new Config("chain", 4, CHAIN), new Config("wide", 4, WIDE), mix);

        List<Config> robustness = new ArrayList<>();
        for (int silent : new int[] {0, 1, 5, 10}) {
            Config c = new Config("" + silent, 1, DIAMOND);
            c.silentClients = silent;
            robustness.add(c);
        }

        boolean valid = runTest("scalability", 0, scalability, rows);
        valid &= runTest("workload", 5, workload, rows);
        valid &= runTest("robustness", 5, robustness, rows);
        return valid;
    }

    private boolean runTest(String test, int delay, List<Config> configs, List<String> rows) throws InterruptedException {
        System.out.println();
        System.out.println("== " + test + " (agents with " + delay + " ms)");
        List<String> testRows = new ArrayList<>();
        List<Process> agents = new ArrayList<>();
        List<Integer> agentIds = new ArrayList<>();
        try (ClientLibrary admin = new ClientLibrary("localhost", serverPort)) {
            admin.login("admin", "admin");
            try {
                for (String type : new String[] {"A", "B", "C"}) {
                    int port = freePort();
                    agents.add(startProcess("agent-" + type + "-" + delay + "ms",
                            "BenchAgent", type, "" + port, "" + SLOTS, "" + delay));
                    awaitPort(port);
                    agentIds.add(admin.addAgent(type, "localhost", port, SLOTS));
                }

                // not recorded: lets the JVMs compile the code before the first configuration
                measure(new Config("warmup", 10, DIAMOND), admin);

                System.out.println(pad("config", -9) + pad("operation", -11) + pad("rep", 3)
                        + pad("operations", 12) + pad("per second", 12) + pad("median(ms)", 12) + pad("p95(ms)", 10));
                // whole rounds, so that a slow change in the machine affects every configuration alike
                for (int rep = 1; rep <= repetitions; rep++) {
                    for (Config c : configs) {
                        List<Client> clients = measure(c, admin);
                        testRows.add(report(test, delay, c, rep, "submit", clients));
                        if (c.withStatus) {
                            testRows.add(report(test, delay, c, rep, "status", clients));
                        }
                    }
                }
                rows.addAll(testRows);
                return true;
            } finally {
                for (int id : agentIds) {
                    try {
                        admin.removeAgent(id);
                    } catch (IOException e) {
                        // already gone: must not hide the original error or keep the others registered
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("TEST INVALID: " + e.getMessage());
            return false;
        } finally {
            for (Process p : agents) {
                p.destroyForcibly();
                p.waitFor();
            }
        }
    }

    // ---- measurement ----

    /** Runs one configuration once. The clients go from the warm-up to the measurement without stopping. */
    private List<Client> measure(Config c, ClientLibrary admin) throws Exception {
        List<SilentClient> silent = new ArrayList<>();
        List<ClientLibrary> connections = new ArrayList<>();
        try {
            String institution = newName("inst"); // shared by all the clients
            for (int i = 0; i < c.silentClients; i++) {
                SilentClient s = new SilentClient(serverPort, newName("silent"), institution);
                silent.add(s);
                s.start();
            }
            int sentBefore = silent.isEmpty() ? 0 : awaitStalled(silent, admin);

            List<Client> clients = new ArrayList<>();
            for (int i = 0; i < c.clients; i++) {
                ClientLibrary connection = new ClientLibrary("localhost", serverPort);
                connections.add(connection);
                String user = newName("user");
                connection.register(user, "pw", institution);
                connection.login(user, "pw");
                clients.add(new Client(connection, user, c));
            }

            long from = System.nanoTime() + warmupMillis * 1_000_000L;
            long to = from + measureMillis * 1_000_000L;
            for (Client client : clients) {
                client.from = from;
                client.to = to;
                client.start();
            }
            for (Client client : clients) {
                long left = (to - System.nanoTime()) / 1_000_000 + 30_000;
                client.join(Math.max(1, left)); // also makes the results of the thread visible
                if (client.isAlive()) throw new IOException("a request got no reply in 30 s");
            }
            for (Client client : clients) {
                if (client.failure != null) throw client.failure;
            }
            if (!silent.isEmpty() && totalSent(silent) != sentBefore) {
                throw new IOException("the silent clients resumed during the measurement");
            }
            return clients;
        } finally {
            for (ClientLibrary connection : connections) {
                connection.close();
            }
            for (SilentClient s : silent) {
                s.close(); // also unblocks a thread stuck in send()
                s.join();
            }
        }
    }

    /** Sends requests until the end of the measurement and keeps the latency of those that ended inside it. */
    private static class Client extends Thread {
        private final ClientLibrary connection;
        private final String user;
        private final Config config;
        private long from;
        private long to;
        private final List<Long> submitLatencies = new ArrayList<>();
        private final List<Long> statusLatencies = new ArrayList<>();
        private Exception failure;

        Client(ClientLibrary connection, String user, Config config) {
            this.connection = connection;
            this.user = user;
            this.config = config;
        }

        @Override
        public void run() {
            try {
                int submitted = 0;
                for (int i = 1; System.nanoTime() - to < 0; i++) {
                    if (config.withStatus && i % 10 == 0) {
                        long start = System.nanoTime();
                        ClientStatus status = connection.getStatus();
                        record(start, statusLatencies);
                        checkStatus(status, submitted);
                    } else {
                        // unique, so a reply delivered to the wrong request is detected
                        List<String> input = Arrays.asList(user + "-" + i + "-x", user + "-" + i + "-y");
                        long start = System.nanoTime();
                        List<String> reply = connection.submit(config.graph, input);
                        record(start, submitLatencies);
                        submitted++;
                        checkReply(config.graph, input, reply);
                    }
                }
            } catch (Exception e) {
                failure = e;
            }
        }

        private void record(long start, List<Long> latencies) {
            long end = System.nanoTime();
            if (end - from >= 0 && end - to <= 0) {
                latencies.add(end - start);
            }
        }

        /** The client has no task running when it asks, and each stage cost 1 token. */
        private void checkStatus(ClientStatus status, int submitted) throws IOException {
            int expected = submitted * config.graph.getNodes().size();
            if (!status.tasks.isEmpty() || status.userUsed != expected) {
                throw new IOException("wrong status: " + status.tasks.size() + " tasks running and "
                        + status.userUsed + " tokens used, expected 0 and " + expected);
            }
        }
    }

    private static void checkReply(Graph graph, List<String> input, List<String> reply) throws IOException {
        List<String> expected = expectedOutput(graph, input);
        List<String> actual = new ArrayList<>(reply);
        expected.sort(null); // the order of the inputs of a stage is not defined
        actual.sort(null);
        if (!expected.equals(actual)) {
            throw new IOException("wrong reply: expected " + expected + ", received " + actual);
        }
    }

    // ---- clients that never read ----

    /** Submits tasks without ever reading a reply, until its connection is closed. */
    private static class SilentClient extends Thread {
        private final TaggedConnection connection;
        private final String user;
        private final String institution;
        private final ReentrantLock lock = new ReentrantLock();
        private int sent = 0;
        private boolean stopped = false;

        SilentClient(int port, String user, String institution) throws IOException {
            this.connection = new TaggedConnection(new Socket("localhost", port));
            this.user = user;
            this.institution = institution;
        }

        @Override
        public void run() {
            List<String> input = Arrays.asList("x".repeat(1000)); // large replies fill the buffers sooner
            try {
                // the server handles the frames of a session in order, so no reply is needed
                connection.send(1, MessageType.REGISTO, new Registration(user, "pw", institution));
                connection.send(2, MessageType.LOGIN, new Login(user, "pw"));
                for (int tag = 3; true; tag++) {
                    connection.send(tag, MessageType.SUBMETER, new Submission(DIAMOND, input));
                    update(1, false);
                }
            } catch (IOException e) {
                update(0, true); // expected when close() is called
            }
        }

        private void update(int newlySent, boolean nowStopped) {
            lock.lock();
            try {
                sent += newlySent;
                stopped = nowStopped;
            } finally {
                lock.unlock();
            }
        }

        int getSent() throws IOException {
            lock.lock();
            try {
                if (stopped) throw new IOException("a silent client lost its connection");
                return sent;
            } finally {
                lock.unlock();
            }
        }

        void close() throws IOException {
            connection.close();
        }
    }

    private static int totalSent(List<SilentClient> silent) throws IOException {
        int total = 0;
        for (SilentClient s : silent) {
            total += s.getSent();
        }
        return total;
    }

    /**
     * Waits until the server stopped reading from the silent clients and finished their tasks.
     * Before that they also compete for the agents, like any other client would.
     */
    private static int awaitStalled(List<SilentClient> silent, ClientLibrary admin) throws Exception {
        int previous = -1;
        int quiet = 0;
        for (int second = 0; second < STALL_TIMEOUT; second++) {
            Thread.sleep(1000);
            int sent = totalSent(silent);
            quiet = sent > 0 && sent == previous && isIdle(admin.getSystemStatus()) ? quiet + 1 : 0;
            if (quiet == 2) return sent;
            previous = sent;
        }
        throw new IOException("the silent clients did not stall within " + STALL_TIMEOUT + " s");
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

    // ---- results ----

    private String report(String test, int delay, Config c, int rep, String operation, List<Client> clients)
            throws IOException {
        List<Long> latencies = new ArrayList<>();
        for (Client client : clients) {
            latencies.addAll(operation.equals("submit") ? client.submitLatencies : client.statusLatencies);
        }
        if (latencies.isEmpty()) {
            throw new IOException("no " + operation + " finished during the measurement");
        }
        latencies.sort(null);
        double throughput = round(latencies.size() * 1000.0 / measureMillis);
        double median = percentile(latencies, 50);
        double p95 = percentile(latencies, 95);

        System.out.println(pad(c.name, -9) + pad(operation, -11) + pad("" + rep, 3) + pad("" + latencies.size(), 12)
                + pad("" + throughput, 12) + pad("" + median, 12) + pad("" + p95, 10));
        return test + "," + c.name + "," + operation + "," + rep + "," + c.clients + "," + delay + ","
                + latencies.size() + "," + throughput + "," + median + "," + p95;
    }

    /** Nearest-rank percentile, in ms. */
    private static double percentile(List<Long> sorted, int p) {
        int rank = (int) Math.ceil(sorted.size() * p / 100.0);
        return round(sorted.get(rank - 1) / 1e6);
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }

    private static String pad(String s, int width) {
        String spaces = " ".repeat(Math.max(0, Math.abs(width) - s.length()));
        return width < 0 ? s + spaces : spaces + s;
    }

    // ---- graphs ----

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
        inputs.put(1, input);
        List<String> output = new ArrayList<>();
        for (int id = 1; id <= g.getNodes().size(); id++) {
            output = new ArrayList<>();
            for (String s : inputs.get(id)) {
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

    private String newName(String prefix) {
        return prefix + nextName++;
    }

    // ---- processes ----

    private static Process startProcess(String name, String... args) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(System.getProperty("java.home") + "/bin/java");
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.addAll(Arrays.asList(args));
        Process p = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(new File("logs/benchmark-" + name + ".log")).start();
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
        throw new IOException("nothing is listening on port " + port + "; see logs/benchmark-*.log");
    }

    // ---- machine information ----

    private static String machineInfo(String machine) {
        String cpu = valueOf("/proc/cpuinfo", "model name"); // Linux
        if (cpu == null) cpu = output("sysctl", "-n", "machdep.cpu.brand_string"); // macOS
        if (cpu == null) cpu = System.getenv("PROCESSOR_IDENTIFIER"); // Windows
        String memory = valueOf("/proc/meminfo", "MemTotal"); // Linux only, "... kB"
        String ram = memory == null ? null : "" + Math.round(Long.parseLong(memory.split(" ")[0]) / 1048576.0);

        String commit = output("git", "rev-parse", "--short", "HEAD");
        if (commit != null && output("git", "status", "--porcelain", "src") != null) {
            commit += "+changes"; // src/ is not what was committed
        }
        return machine + "," + clean(System.getProperty("os.name")) + "," + clean(cpu) + ","
                + Runtime.getRuntime().availableProcessors() + "," + clean(ram) + ","
                + clean(System.getProperty("java.version")) + "," + clean(commit);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? "unknown" : value.trim().replace(',', ' ');
    }

    /** Value of the first "key : value" line with this key, or null. */
    private static String valueOf(String path, String key) {
        try (BufferedReader in = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = in.readLine()) != null) {
                int colon = line.indexOf(':');
                if (colon > 0 && line.substring(0, colon).trim().equals(key)) {
                    return line.substring(colon + 1).trim();
                }
            }
        } catch (IOException e) {
            // file not available on this system
        }
        return null;
    }

    /** First line written by a command, or null if it wrote nothing or failed. */
    private static String output(String... command) {
        try {
            Process p = new ProcessBuilder(command).start();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String first = in.readLine();
                while (in.readLine() != null) {
                    // read everything, so the command can finish
                }
                return p.waitFor() == 0 ? first : null;
            }
        } catch (IOException | InterruptedException e) {
            return null; // command not available
        }
    }
}
