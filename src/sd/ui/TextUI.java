package sd.ui;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import sd.client.ClientLibrary;
import sd.client.NotificationListener;
import sd.common.ClientStatus;
import sd.common.Graph;
import sd.common.SystemStatus;

public class TextUI {
    private static int nextJobId = 1;
    private static final ReentrantLock OUT_LOCK = new ReentrantLock();
    private static boolean exiting = false;

    private static void println(String s) {
        OUT_LOCK.lock();
        try {
            System.out.println(s);
        } finally {
            OUT_LOCK.unlock();
        }
    }

    private static void printError(String s) {
        OUT_LOCK.lock();
        try {
            if (!exiting) {
                System.out.println(s);
            }
        } finally {
            OUT_LOCK.unlock();
        }
    }

    private static void setExiting() {
        OUT_LOCK.lock();
        try {
            exiting = true;
        } finally {
            OUT_LOCK.unlock();
        }
    }

    private static void print(String s) {
        OUT_LOCK.lock();
        try {
            System.out.print(s);
        } finally {
            OUT_LOCK.unlock();
        }
    }

    private static void printMenu() {
        OUT_LOCK.lock();
        try {
            System.out.println("\n1) Submeter grafo (em segundo plano)");
            System.out.println("2) Adicionar agente (admin)");
            System.out.println("3) Remover agente (admin)");
            System.out.println("4) Nova janela de tokens (admin)");
            System.out.println("5) Consultar o meu estado");
            System.out.println("6) Estado do sistema (admin)");
            System.out.println("7) Adicionar agente via node local (admin)");
            System.out.println("0) Sair");
            System.out.print("> ");
        } finally {
            OUT_LOCK.unlock();
        }
    }

    public static void main(String[] args) throws IOException {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 12345;
        NotificationListener listener = new NotificationListener() {
            @Override
            public void onTaskBlocked(int tag) {
                println("[AVISO] Pedido " + tag + " bloqueado (sem tokens)");
            }

            @Override
            public void onTaskResumed(int tag) {
                println("[AVISO] Pedido " + tag + " retomado");
            }
        };

        try (ClientLibrary client = new ClientLibrary(host, port, listener)) {
            BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in));

            String username = authenticate(stdin, client);
            if (username == null) {
                return;
            }

            System.out.println("Sessao iniciada como " + username + ".");

            while (true) {
                printMenu();

                String option = stdin.readLine();
                if (option == null || option.trim().equals("0")) {
                    setExiting();
                    break;
                }

                if (option.trim().equals("1")) {
                    handleSubmit(stdin, client);
                } else if (option.trim().equals("2")) {
                    handleAddAgent(stdin, client);
                } else if (option.trim().equals("3")) {
                    handleRemoveAgent(stdin, client);
                } else if (option.trim().equals("4")) {
                    handleNewWindow(stdin, client);
                } else if (option.trim().equals("5")) {
                    handleStatus(client);
                } else if (option.trim().equals("6")) {
                    handleSystemStatus(client);
                } else if (option.trim().equals("7")) {
                    handleAddAgentViaNode(stdin, client);
                } else {
                    println("Opcao invalida.");
                }
            }
        }
    }

    private static String authenticate(BufferedReader stdin, ClientLibrary client) throws IOException {
        while (true) {
            System.out.println("\n=== Autenticacao ===");
            System.out.println("1) Login");
            System.out.println("2) Registar");
            System.out.println("0) Sair");
            System.out.print("> ");

            String option = stdin.readLine();
            if (option == null || option.trim().equals("0")) {
                return null;
            }

            option = option.trim();
            if (option.equals("1")) {
                System.out.print("Nome: ");
                String name = stdin.readLine();
                if (name == null) {
                    return null;
                }
                System.out.print("Password: ");
                String password = stdin.readLine();
                if (password == null) {
                    return null;
                }

                try {
                    client.login(name.trim(), password);
                    return name.trim();
                } catch (IOException e) {
                    System.out.println("Erro: " + e.getMessage());
                }
            } else if (option.equals("2")) {
                System.out.print("Nome: ");
                String name = stdin.readLine();
                if (name == null) {
                    return null;
                }
                System.out.print("Password: ");
                String password = stdin.readLine();
                if (password == null) {
                    return null;
                }
                System.out.print("Instituicao: ");
                String institution = stdin.readLine();
                if (institution == null) {
                    return null;
                }

                name = name.trim();
                institution = institution.trim();
                if (name.isEmpty() || password.isEmpty() || institution.isEmpty()) {
                    System.out.println("Nome, password e instituicao sao obrigatorios.");
                    continue;
                }

                try {
                    client.register(name, password, institution);
                    System.out.println("Registo efetuado. Faz login para continuar.");
                } catch (IOException e) {
                    System.out.println("Erro: " + e.getMessage());
                }
            } else {
                System.out.println("Opcao invalida.");
            }
        }
    }

    private static void handleSubmit(BufferedReader stdin, ClientLibrary client) throws IOException {
        Graph graph = readGraph(stdin);
        if (graph == null) {
            return;
        }

        List<String> input = readInput(stdin);
        submitInBackground(client, graph, input);
    }

    private static List<String> readInput(BufferedReader stdin) throws IOException {
        println("Escreve as strings de entrada (uma por linha, linha vazia para enviar):");
        List<String> input = new ArrayList<>();

        while (true) {
            String line = stdin.readLine();
            if (line == null || line.isEmpty()) {
                break;
            }
            input.add(line);
        }

        return input;
    }

    private static Graph readGraph(BufferedReader stdin) throws IOException {
        OUT_LOCK.lock();
        try {
            System.out.println("1) Exemplo do enunciado: A -> (B, C) -> A");
            System.out.println("2) Construir grafo manualmente");
            System.out.print("> ");
        } finally {
            OUT_LOCK.unlock();
        }

        String choice = stdin.readLine();
        if (choice == null) {
            return null;
        }

        choice = choice.trim();
        if (choice.equals("1")) {
            Graph g = new Graph();
            g.addNode(1, "A");
            g.addNode(2, "B");
            g.addNode(3, "C");
            g.addNode(4, "A");
            g.addEdge(1, 2);
            g.addEdge(1, 3);
            g.addEdge(2, 4);
            g.addEdge(3, 4);
            return g;
        } else if (choice.equals("2")) {
            return readManualGraph(stdin);
        } else {
            println("Opcao invalida");
            return null;
        }
    }

    private static Graph readManualGraph(BufferedReader stdin) throws IOException {
        Graph g = new Graph();

        println("Etapas (<id> <tipo>, linha vazia para terminar):");
        while (true) {
            String line = stdin.readLine();
            if (line == null || line.isBlank()) {
                break;
            }
            String[] parts = line.trim().split("\\s+");
            if (parts.length != 2) {
                println("Formato esperado: <id> <tipo> (ex.: 1 A)");
                continue;
            }
            try {
                int id = Integer.parseInt(parts[0]);
                g.addNode(id, parts[1]);
            } catch (NumberFormatException e) {
                println("Erro: o id tem de ser um numero inteiro.");
            } catch (IllegalArgumentException e) {
                println("Erro: " + e.getMessage());
            }
        }

        println("Dependencias (<origem> <destino>, linha vazia para terminar):");
        while (true) {
            String line = stdin.readLine();
            if (line == null || line.isBlank()) {
                break;
            }
            String[] parts = line.trim().split("\\s+");
            if (parts.length != 2) {
                println("Formato esperado: <origem> <destino> (ex.: 1 2)");
                continue;
            }
            try {
                int from = Integer.parseInt(parts[0]);
                int to = Integer.parseInt(parts[1]);
                g.addEdge(from, to);
            } catch (NumberFormatException e) {
                println("Erro: origem e destino tem de ser numeros inteiros.");
            } catch (IllegalArgumentException e) {
                println("Erro: " + e.getMessage());
            }
        }

        return g;
    }

    private static void submitInBackground(ClientLibrary client, Graph graph, List<String> input) {
        int jobId = nextJobId++;
        println("Tarefa #" + jobId + " submetida em segundo plano.");

        new Thread(() -> {
            try {
                List<String> reply = client.submit(graph, input);
                OUT_LOCK.lock();
                try {
                    System.out.println("\n[Tarefa #" + jobId + "] Resposta (" + reply.size() + " strings):");
                    for (String s : reply) {
                        System.out.println("<- " + s);
                    }
                } finally {
                    OUT_LOCK.unlock();
                }
            } catch (IOException e) {
                printError("\n[Tarefa #" + jobId + "] Erro: " + e.getMessage());
            }
        }).start();
    }

    private static void handleAddAgent(BufferedReader stdin, ClientLibrary client) throws IOException {
        print("Tipo: ");
        String type = stdin.readLine();
        print("Host: ");
        String agentHost = stdin.readLine();
        print("Porto: ");
        String portText = stdin.readLine();
        print("N (max. concorrentes): ");
        String nText = stdin.readLine();

        if (type == null || agentHost == null || portText == null || nText == null) {
            return;
        }

        int agentPort;
        int n;
        try {
            agentPort = Integer.parseInt(portText.trim());
            n = Integer.parseInt(nText.trim());
        } catch (NumberFormatException e) {
            println("Erro: porto e N tem de ser numeros.");
            return;
        }

        try {
            int id = client.addAgent(type.trim(), agentHost.trim(), agentPort, n);
            println("Agente registado com id " + id + ".");
        } catch (IOException e) {
            println("Erro: " + e.getMessage());
        }
    }

    private static void handleAddAgentViaNode(BufferedReader stdin, ClientLibrary client) throws IOException {
        print("Host do nó: ");
        String nodeHost = stdin.readLine();
        print("Porto do nó: ");
        String nodePortText = stdin.readLine();
        print("Tipo: ");
        String type = stdin.readLine();
        print("Host do agente: ");
        String agentHost = stdin.readLine();
        print("Porto do agente: ");
        String portText = stdin.readLine();
        print("N (max. concorrentes): ");
        String nText = stdin.readLine();

        if (nodeHost == null || nodePortText == null || type == null
                || agentHost == null || portText == null || nText == null) {
            return;
        }

        int nodePort;
        int agentPort;
        int n;
        try {
            nodePort = Integer.parseInt(nodePortText.trim());
            agentPort = Integer.parseInt(portText.trim());
            n = Integer.parseInt(nText.trim());
        } catch (NumberFormatException e) {
            println("Erro: portos e N tem de ser numeros.");
            return;
        }

        try {
            int id = client.addAgent(type.trim(), agentHost.trim(), agentPort, n,
                    nodeHost.trim(), nodePort);
            println("Agente registado com id " + id + " via node local.");
        } catch (IOException e) {
            println("Erro: " + e.getMessage());
        }
    }

    private static void handleRemoveAgent(BufferedReader stdin, ClientLibrary client) throws IOException {
        print("Id do agente: ");
        String idText = stdin.readLine();
        if (idText == null) {
            return;
        }

        final int id;
        try {
            id = Integer.parseInt(idText.trim());
        } catch (NumberFormatException e) {
            println("Erro: o id tem de ser um numero inteiro.");
            return;
        }

        println("Remocao do agente " + id + " pedida.");
        new Thread(() -> {
            try {
                client.removeAgent(id);
                println("Agente " + id + " removido.");
            } catch (IOException e) {
                printError("Erro: " + e.getMessage());
            }
        }).start();
    }

    private static void handleStatus(ClientLibrary client) {
        try {
            ClientStatus s = client.getStatus();
            println("Tokens: cliente " + s.userUsed + "/" + s.userLimit
                    + ", instituicao " + s.instUsed + "/" + s.instLimit);
            println("Tarefas em curso: " + s.tasks.size());
            for (ClientStatus.TaskInfo t : s.tasks) {
                println("  Pedido " + t.tag + ": " + t.done + "/" + t.total + " etapas feitas, "
                        + t.blocked + " bloqueada(s)");
            }
        } catch (IOException e) {
            println("Erro: " + e.getMessage());
        }
    }

    private static void handleSystemStatus(ClientLibrary client) {
        try {
            SystemStatus s = client.getSystemStatus();
            println("Agentes registados: " + s.agents.size());
            for (SystemStatus.AgentInfo a : s.agents) {
                println("  #" + a.id + " tipo " + a.type + " em " + a.host + ":" + a.port
                        + ", slots ocupados " + a.active + "/" + a.slots + ", " + a.state);
            }
            println("Etapas a espera de slot, por tipo: " + s.queued);
        } catch (IOException e) {
            println("Erro: " + e.getMessage());
        }
    }

    private static void handleNewWindow (BufferedReader stdin, ClientLibrary client) throws IOException {
        print("Instituicao: (0=cliente,1=instituicao)");
        String isInstitutionStr = stdin.readLine();
        print("Nome: ");
        String nome = stdin.readLine();

        if (isInstitutionStr == null || nome == null) return;

        boolean isInstitution;
        if (isInstitutionStr.trim().equals("1")) isInstitution = true;
        else if (isInstitutionStr.trim().equals("0")) isInstitution = false;
        else {
            println("Erro: instituicao tem de ser 0 ou 1");
            return;
        }

        try {
            client.newWindow(isInstitution, nome.trim());
            println("Janela registada: {Instituicao:"+isInstitution+",Nome:\""+nome+"\"}");
        } catch (IOException e) {
            println("Erro: " + e.getMessage());
        }
    }
}
