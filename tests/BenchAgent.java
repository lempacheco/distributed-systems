import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/**
 * Agent for the benchmarks: same protocol and output as agent.jar ("x" becomes "x->TYPE"), with a
 * chosen delay per stage. Each reply is sent with a single flush.
 */
public class BenchAgent {
    public static void main(String[] args) throws IOException {
        if (args.length != 4) {
            System.err.println("Usage: java BenchAgent <type> <port> <N> <delay ms>");
            System.exit(1);
        }
        String type = args[0];
        ServerSocket server = new ServerSocket(Integer.parseInt(args[1]));
        int n = Integer.parseInt(args[2]);
        int delay = Integer.parseInt(args[3]);
        for (int i = 0; i < n; i++) {
            new Thread(() -> acceptLoop(server, type, delay)).start();
        }
    }

    private static void acceptLoop(ServerSocket server, String type, int delay) {
        while (true) {
            try (Socket socket = server.accept()) {
                serve(socket, type, delay);
            } catch (IOException | InterruptedException e) {
                // connection closed by the server: accept the next one
            }
        }
    }

    private static void serve(Socket socket, String type, int delay) throws IOException, InterruptedException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        while (true) {
            int count = in.readInt();
            List<String> strings = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                strings.add(in.readUTF());
            }
            if (delay > 0) {
                Thread.sleep(delay);
            }
            out.writeInt(count);
            for (String s : strings) {
                out.writeUTF(s + "->" + type);
            }
            out.flush();
        }
    }
}
