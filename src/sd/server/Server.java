package sd.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import sd.common.TaggedConnection;

public class Server {

    public static void main(String[] args) throws IOException {
        if (args.length < 1){
            System.err.println("Usage: java sd.server.Server <port>"); 
            System.exit(1);
        }

        int port = Integer.parseInt(args[0]); 

        AgentRegistry registry = new AgentRegistry();
        Scheduler scheduler = new Scheduler();

        try (ServerSocket ss = new ServerSocket(port)) {
            System.out.println("Listening server on port " + port); 

            while(true) {
                Socket socket = ss.accept(); 
                try{
                    TaggedConnection conn = new TaggedConnection(socket);  // framed connection
                    ClientWriter writer = new ClientWriter(conn);
                    ClientSession session = new ClientSession(conn, writer, registry, scheduler);

                    new Thread(writer).start();
                    new Thread(session).start();

                } catch (IOException e){
                    try { 
                        socket.close();
                    } catch (IOException ignored) {}
                }
            }
        }
    }
}
