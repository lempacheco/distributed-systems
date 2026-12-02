package sd.server;

import java.io.IOException;

import sd.common.Message;
import sd.common.MessageType;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;

public class ClientSession implements Runnable{
    private final TaggedConnection conn; 
    private final ClientWriter writer; 
    private final AgentConnection agent; 


    public ClientSession(TaggedConnection conn, ClientWriter writer, AgentConnection agent) {
        this.conn = conn;
        this.writer = writer;
        this.agent = agent;
    }

    @Override
    public void run() {
        try {
            while (true) {
                Frame f = conn.receive();  // blocks until a request arrives

                MessageType t = MessageType.fromCode(f.type);
                if (t == null) {
                    sendError(f.tag, "unknown message type: " + f.type);
                    continue;
                }

                switch (t) {
                    case SUBMETER:
                        handleSubmit(f);
                        break;
                    default:
                        sendError(f.tag, "not implemented");
                        break;
                }
            }
        } catch (IOException e) {
            // EOF or socket closed: the client left
        } finally {
            writer.close();
        }
    }

    private void handleSubmit(Frame f) {
        SubmitTask task = new SubmitTask(f, writer, agent);   // 1. the work to do
        Thread t = new Thread(task);                          // 2. create the thread
        t.start();
    }

    private void sendError(int tag, String reason) {
        writer.enqueue(new Frame(tag, MessageType.ERRO.code, Message.encodeText(reason)));
    }

}
