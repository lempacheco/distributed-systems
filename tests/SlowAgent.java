import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/**
 * Same protocol and output as agent.jar ("x" becomes "x->TYPE"), but each stage takes 10 ms.
 * Like agent.jar, it serves at most N connections at a time, one RPC at a time on each.
 */
public class SlowAgent {
    private static final int STAGE_MILLIS = 10;

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("Usage: java SlowAgent <type> <port> <N>");
            System.exit(1);
        }
        String type = args[0];
        ServerSocket server = new ServerSocket(Integer.parseInt(args[1]));
        int n = Integer.parseInt(args[2]);

        for (int i = 0; i < n; i++) {
            new Thread(() -> acceptLoop(server, type)).start();
        }
        System.out.println("Slow agent " + type + " on port " + args[1] + " (N=" + n + ")");
    }

    private static void acceptLoop(ServerSocket server, String type) {
        while (true) {
            try (Socket socket = server.accept()) {
                serve(socket, type);
            } catch (EOFException e) {
                // the server closed the connection: accept the next one
            } catch (IOException | InterruptedException e) {
                System.err.println("connection failed: " + e.getMessage());
            }
        }
    }

    private static void serve(Socket socket, String type) throws IOException, InterruptedException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        while (true) {
            int count = in.readInt();
            List<String> strings = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                strings.add(in.readUTF());
            }

            Thread.sleep(STAGE_MILLIS);

            out.writeInt(count);
            for (String s : strings) {
                out.writeUTF(s + "->" + type);
            }
            out.flush();
        }
    }
}
