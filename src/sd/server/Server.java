package sd.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import sd.common.TaggedConnection;

public class Server {

    private static final int MAX_RPC_SECONDS = 120;

    public static void main(String[] args) throws IOException {
        if (args.length != 1 && args.length != 4 && args.length != 7) {
            System.err.println(
                    "Usage: java sd.server.Server <port> " +
                            "[T LC LI [adminName adminPassword adminInstitution]]");
            System.exit(1);
        }

        int port = Integer.parseInt(args[0]);

        int T = args.length >= 4 ? Integer.parseInt(args[1]) : 1;
        int LC = args.length >= 4 ? Integer.parseInt(args[2]) : 4;
        int LI = args.length >= 4 ? Integer.parseInt(args[3]) : 6;

        if (T <= 0 || LC < T || LI < T) {
            System.err.println("Invalid token limits: expected T > 0, LC >= T, LI >= T");
            System.exit(1);
        }

        AgentRegistry registry = new AgentRegistry();
        NodeRegistry nodeRegistry = new NodeRegistry();
        Scheduler scheduler = new Scheduler();
        TokenManager tokenManager = new TokenManager(T, LC, LI, scheduler);

        String adminName = args.length == 7 ? args[4] : "admin";
        String adminPassword = args.length == 7 ? args[5] : "admin";
        String adminInstitution = args.length == 7 ? args[6] : "SD";

        Accounts accounts = new Accounts(adminName, adminPassword, adminInstitution);
        GraphValidator validator = new GraphValidator(registry);

        try (ServerSocket ss = new ServerSocket(port)) {
            System.out.println("Listening server on port " + port);
            new Thread(new AgentWatchdog(registry, MAX_RPC_SECONDS)).start();

            while (true) {
                Socket socket = ss.accept();
                try {
                    TaggedConnection conn = new TaggedConnection(socket); // framed connection
                    ClientWriter writer = new ClientWriter(conn);
                    ClientSession session = new ClientSession(
                            conn, writer, registry, scheduler, tokenManager, accounts, validator, nodeRegistry);

                    new Thread(writer).start();
                    new Thread(session).start();

                } catch (IOException e) {
                    try {
                        socket.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }
}
