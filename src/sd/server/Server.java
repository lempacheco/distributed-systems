package sd.server;

import sd.common.TaggedConnection;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class Server {

    public static void main(String[] args) throws IOException {
        if (args.length != 3 && args.length != 6) {
            System.err.println(
                "Usage: java sd.server.Server <port> <agentHost> <agentPort> " +
                "[adminName adminPassword adminInstitution]"
            );
            System.exit(1);
        }

        int port = Integer.parseInt(args[0]); 
        String agentHost = args[1]; 
        int agentPort = Integer.parseInt(args[2]); 

        String adminName = args.length == 6 ? args[3] : "admin";
        String adminPassword = args.length == 6 ? args[4] : "admin";
        String adminInstitution = args.length == 6 ? args[5] : "SD";

        Accounts accounts = new Accounts(adminName, adminPassword, adminInstitution);
        AgentConnection agent = new AgentConnection(agentHost, agentPort);

        try (ServerSocket ss = new ServerSocket(port)) {
            System.out.println("Listening server on port " + port); 

            while(true) {
                Socket socket = ss.accept(); 
                try{
                    TaggedConnection conn = new TaggedConnection(socket);  // framed connection
                    ClientWriter writer = new ClientWriter(conn);
                    ClientSession session = new ClientSession(conn, writer, agent, accounts);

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
