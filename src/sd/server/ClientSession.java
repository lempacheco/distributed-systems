package sd.server;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import sd.common.Message;
import sd.common.MessageType;
import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;

public class ClientSession implements Runnable{
    private final TaggedConnection conn; 
    private final ClientWriter writer; 
    private final AgentRegistry registry;
    private final Scheduler scheduler;


    public ClientSession(TaggedConnection conn, ClientWriter writer, AgentRegistry registry, Scheduler scheduler) {
        this.conn = conn;
        this.writer = writer;
        this.registry = registry;
        this.scheduler = scheduler;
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
                    case ADD_AGENTE:
                        handleNewAgent(f);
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
        List<String> input;
        try {
            input = Message.decodeStrings(f.data);
        } catch (IOException e) {
            sendError(f.tag, "malformed SUBMETER request");
            return;
        }
        if (!this.registry.hasType("A")) {sendError(f.tag, "No agents of that type"); return;}
        Job job = new Job("A", input, f.tag, writer); //"A" temp, until graphs are done
        this.scheduler.enqueueJob(job);
    }

    private void handleNewAgent(Frame f) {
        DataInputStream data;
        ByteArrayInputStream byteData = new ByteArrayInputStream(f.data);
        data = new DataInputStream(byteData);

        String type, host;
        int port, N;

        //readUTF
        try {
            type = data.readUTF();
            host = data.readUTF();
            port = data.readInt();
            N = data.readInt();
        } catch (IOException e) {
            sendError(f.tag, "Incorrect read");
            return;
        }

        if (type.isBlank()) {sendError(f.tag, "Invalid type"); return;}
        if (host.isBlank()) {sendError(f.tag, "Invalid host"); return;}
        if (port < 1 || port > 65535) {sendError(f.tag, "Invalid port"); return;}
        if (N < 1) {sendError(f.tag, "Invalid N"); return;}

        ArrayList<AgentConnection> conns = new ArrayList<>();
        try {
            for (int i = 0; i < N; i++) {
                conns.add(new AgentConnection(host, port));
            }
        } catch (IOException e) {
            for (AgentConnection c : conns) {
                c.close();
            }
            sendError(f.tag, "Cannot connect to agent at " + host + ":" + port);
            return;
        }

        int id = registry.registAgent(type, host, port, N, conns);
        for (AgentConnection c : conns) {
            new Thread(new AgentWorker(type, c, scheduler)).start();
        }
        writer.enqueue(new Frame(f.tag, MessageType.OK.code, Message.encodeText(String.valueOf(id))));
    }

    private void sendError(int tag, String reason) {
        writer.enqueue(new Frame(tag, MessageType.ERRO.code, Message.encodeText(reason)));
    }

}
