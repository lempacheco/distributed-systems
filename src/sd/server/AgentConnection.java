package sd.server;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

public class AgentConnection {
    private final String host;
    private final int port;

    private final Socket socket;
    private final DataInputStream in;    // reads the agent's reply
    private final DataOutputStream out;  // writes the request to the agent
    private final ReentrantLock lock = new ReentrantLock();

    public AgentConnection(String host, int port) throws IOException {
        this.host = host;
        this.port = port;
        this.socket = new Socket(host, port);
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

    /**
     * Sends one RPC to the agent and waits for its reply.
     * Thread-safe: concurrent callers are served one at a time.
     */
    public List<String> call(List<String> input) throws IOException {
        int count = input.size();
        this.lock.lock();
        try {

            //writing to output N times. N=input's size
            out.writeInt(count);
            for (int i=0; i<count; i++) {
                out.writeUTF(input.get(i));
            }
            out.flush();

            //reading reply
            int n = in.readInt();
            List<String> result = new ArrayList<>();

            for (int i=0; i<n; i++) {
                result.add(in.readUTF());
            }

            return result;
        } finally {
            this.lock.unlock();
        }
    }

    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {}
    }

}
