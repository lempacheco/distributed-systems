package sd.node;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Local data node: runs on the same machine as the agents. It stores stage outputs
 * in memory and resolves local references without sending them through the coordinator.
 */
public class LocalNode {
    private final int port;
    private final NodeStore store = new NodeStore();

    public LocalNode(int port) {
        this.port = port;
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            System.err.println("Usage: java sd.node.LocalNode <port>");
            System.exit(1);
        }
        new LocalNode(Integer.parseInt(args[0])).run();
    }

    public void run() throws IOException {
        try (ServerSocket server = new ServerSocket(port)) {
            System.out.println("LocalNode listening on port " + port);
            while (true) {
                Socket socket = server.accept();
                new Thread(new NodeSession(socket, store)).start();
            }
        }
    }
}
