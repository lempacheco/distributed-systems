| Nº       | Nome                                      | Utilizador GitHub |
|----------|-------------------------------------------|-------------------|
| A107009  | Filipa Raquel Ferreira Peixoto            | filipapeixoto25   |
| A107287  | José Luis Borges Pinto                    | queijo12          |
| A112062  | Letícia Maria de Lima Cavalcanti Pacheco  | lempacheco        |
| A106907  | Samuel Gibson Da Cunha Figueiredo Lobato  | SGibss            |

## Compilar e executar

### Requisitos

- **JDK 25** ou superior (o `agent.jar` foi compilado com Java 25). Confirmar com `java -version`.
- `agent.jar` na pasta `agents/`. Não está no repositório: descarregar do eLearning.

Em Arch Linux, para usar o Java 25 em todo o sistema:

```bash
sudo archlinux-java set java-25-openjdk
```

### Compilar

Na raiz do projeto:

```bash
javac -encoding UTF-8 -d out $(find src -name "*.java")
```

### Executar

Usar três terminais, todos na raiz do projeto, por esta ordem:

**1. Agente** (`TIPO:PORTO:N`, em que `N` é o número de etapas concorrentes)

```bash
./start-agents.sh A:9001:2
```

**2. Servidor** (`<porto> <host do agente> <porto do agente>`)

```bash
java -cp out sd.server.Server 12345 localhost 9001
```

**3. Cliente** (`[host] [porto]`, por omissão `localhost 12345`)

```bash
java -cp out sd.ui.TextUI localhost 12345
```

No cliente, escolher `1`, escrever uma string por linha e terminar com uma linha vazia. Com um agente do tipo `A`, a string `ola` devolve `ola->A`.

Para terminar: `0` no cliente e `Ctrl+C` no servidor e no agente.

### Problemas comuns

| Mensagem | Causa e solução |
|---|---|
| `agent.jar needs Java 25 or newer` | O Java ativo é antigo: mudar para o JDK 25. |
| `UnsupportedClassVersionError` | Compilado com um Java mais recente do que o usado para executar: usar o mesmo nos dois. |
| `Connection refused` | O agente (ao arrancar o servidor) ou o servidor (ao arrancar o cliente) ainda não está a correr. |
| `Address already in use` | O porto está ocupado: fechar o processo anterior ou usar outro porto. |
