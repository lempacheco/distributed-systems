package sd.ui;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

import sd.client.ClientLibrary;

public class TextUI {

    public static void main(String[] args) throws IOException {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 12345;

        try (ClientLibrary client = new ClientLibrary(host, port)) {
            BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in));

            String username = authenticate(stdin, client);
            if (username == null) {
                return;
            }

            System.out.println("Sessao iniciada como " + username + ".");

            while (true) {
                System.out.println("\n1) Submeter lista de strings");
                System.out.println("2) Adicionar agente (admin)");
                System.out.println("0) Sair");
                System.out.print("> ");

                String option = stdin.readLine();
                if (option == null || option.trim().equals("0")) {
                    break;
                }

                if (option.trim().equals("1")) {
                    handleSubmit(stdin, client);
                } else if (option.trim().equals("2")) {
                    handleAddAgent(stdin, client);
                } else {
                    System.out.println("Opcao invalida.");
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
        System.out.println("Escreve as strings (uma por linha, linha vazia para enviar):");
        List<String> input = new ArrayList<>();

        while (true) {
            String line = stdin.readLine();
            if (line == null || line.isEmpty()) {
                break;
            }
            input.add(line);
        }

        try {
            List<String> reply = client.submit(input);
            System.out.println("Resposta (" + reply.size() + " strings):");
            for (String s : reply) {
                System.out.println("<- " + s);
            }
        } catch (IOException e) {
            System.out.println("Erro: " + e.getMessage());
        }
    }

    private static void handleAddAgent(BufferedReader stdin, ClientLibrary client) throws IOException {
        System.out.print("Tipo: ");
        String type = stdin.readLine();
        System.out.print("Host: ");
        String agentHost = stdin.readLine();
        System.out.print("Porto: ");
        String portText = stdin.readLine();
        System.out.print("N (max. concorrentes): ");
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
            System.out.println("Erro: porto e N tem de ser numeros.");
            return;
        }

        try {
            int id = client.addAgent(type.trim(), agentHost.trim(), agentPort, n);
            System.out.println("Agente registado com id " + id + ".");
        } catch (IOException e) {
            System.out.println("Erro: " + e.getMessage());
        }
    }
}
