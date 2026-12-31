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
    private final DataInputStream in;
    private final DataOutputStream out;
    private final ReentrantLock lock = new ReentrantLock();

    private final ReentrantLock timeLock = new ReentrantLock();
    private boolean busy = false;
    private boolean expired = false;
    private int seconds = 0;

    public AgentConnection(String host, int port) throws IOException {
        this.host = host;
        this.port = port;
        this.socket = new Socket(host, port);
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

    public List<String> call(List<String> input) throws IOException {
        int count = input.size();
        this.lock.lock();
        try {
            begin();

            // writing to output N times. N=input's size
            out.writeInt(count);
            for (int i=0; i<count; i++) {
                out.writeUTF(input.get(i));
            }
            out.flush();

            // reading reply
            int n = in.readInt();
            List<String> result = new ArrayList<>();

            for (int i=0; i<n; i++) {
                result.add(in.readUTF());
            }

            if (!end()) throw new IOException("agent took too long to reply");
            return result;
        } finally {
            this.lock.unlock();
        }
    }

    private void begin() {
        this.timeLock.lock();
        try {
            this.busy = true;
            this.seconds = 0;
        } finally {
            this.timeLock.unlock();
        }
    }

    private boolean end() {
        this.timeLock.lock();
        try {
            this.busy = false;
            return !this.expired;
        } finally {
            this.timeLock.unlock();
        }
    }

    public void tick(int maxSeconds) {
        this.timeLock.lock();
        try {
            if (!this.busy || this.expired) return;
            if (++this.seconds > maxSeconds) {
                this.expired = true;
                close();
            }
        } finally {
            this.timeLock.unlock();
        }
    }

    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {}
    }

}
