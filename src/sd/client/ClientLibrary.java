package sd.client;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

import sd.common.Message;
import sd.common.MessageType;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;

public class ClientLibrary implements AutoCloseable {

    private int nextTag = 1;
    private final Demultiplexer demux; 

    private final ReentrantLock tagLock = new ReentrantLock();

    public ClientLibrary(String host, int port) throws IOException {
        this(host, port, null); 
    }

    public ClientLibrary(String host, int port, NotificationListener listener) throws IOException {
        this.demux = new Demultiplexer(new TaggedConnection(new Socket(host, port)), listener); 
        this.demux.start();
    }

    /** Submits a task and waits for its result. Can be called by several threads at once. */
    public List<String> submit(List<String> input) throws IOException {
        int tag = newTag();
        byte[] payload = Message.encodeStrings(input);

        demux.send(new Frame(tag, MessageType.SUBMETER.code, payload));
        Frame reply; 
        try {
            reply = demux.receive(tag); 
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); 
            throw new InterruptedIOException("interrupted while waiting for the reply"); 
        } 

        MessageType t = MessageType.fromCode(reply.type);
        if (t == null) {
            throw new IOException("unknown message type: " + reply.type);
        }

        switch (t) {
            case RESULTADO:
                return Message.decodeStrings(reply.data);
            case ERRO:
                throw new IOException(Message.decodeText(reply.data));
            default:
                throw new IOException("unexpected response: " + t);
        }
    }

    private int newTag() {
        tagLock.lock();
        try {
            return nextTag++;
        } finally {
            tagLock.unlock();
        }
    }

    @Override
    public void close() throws IOException {
        demux.close();
    }
}
