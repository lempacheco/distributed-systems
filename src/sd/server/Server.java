package sd.server;

import sd.common.TaggedConnection;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class Server {

    public static void main(String[] args) throws IOException {
        if (args.length < 3){
            System.err.println("Usage: java sd.server.Server <port> <agentHost> <agentPort>"); 
            System.exit(1);
        }

        int port = Integer.parseInt(args[0]); 
        String agentHost = args[1]; 
        int agentPort = Integer.parseInt(args[2]); 

        AgentConnection agent = new AgentConnection(agentHost, agentPort);
        AgentRegistry registry = new AgentRegistry();

        try (ServerSocket ss = new ServerSocket(port)) {
            System.out.println("Listening server on port " + port); 

            while(true) {
                Socket socket = ss.accept(); 
                try{
                    TaggedConnection conn = new TaggedConnection(socket);  // framed connection
                    ClientWriter writer = new ClientWriter(conn);
                    ClientSession session = new ClientSession(conn, writer, agent, registry);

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
