package sd.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import sd.common.TaggedConnection;

public class Server {

    public static void main(String[] args) throws IOException {
        if (args.length != 1 && args.length != 4) {
            System.err.println(
                "Usage: java sd.server.Server <port> " +
                "[adminName adminPassword adminInstitution]"
            );
            System.exit(1);
        }

        int port = Integer.parseInt(args[0]); 

        AgentRegistry registry = new AgentRegistry();
        Scheduler scheduler = new Scheduler();

        String adminName = args.length == 4 ? args[1] : "admin";
        String adminPassword = args.length == 4 ? args[2] : "admin";
        String adminInstitution = args.length == 4 ? args[3] : "SD";

        Accounts accounts = new Accounts(adminName, adminPassword, adminInstitution);
        GraphValidator validator = new GraphValidator(registry);

        try (ServerSocket ss = new ServerSocket(port)) {
            System.out.println("Listening server on port " + port); 

            while(true) {
                Socket socket = ss.accept(); 
                try{
                    TaggedConnection conn = new TaggedConnection(socket);  // framed connection
                    ClientWriter writer = new ClientWriter(conn);
                    ClientSession session = new ClientSession(conn, writer, registry, scheduler, accounts, validator);
                    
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
