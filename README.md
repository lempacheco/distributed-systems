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

**2. Servidor** (`<porto> [<nome admin> <password admin> <instituição admin>]`, por omissão `admin admin SD`)

```bash
java -cp out sd.server.Server 12345
```

**3. Cliente** (`[host] [porto]`, por omissão `localhost 12345`)

```bash
java -cp out sd.ui.TextUI localhost 12345
```

No cliente:

1. Fazer login como administrador (`admin` / `admin`).
2. Escolher `2` e registar o agente: tipo `A`, host `localhost`, porto `9001`, N `2`.
3. Escolher `1`, escrever uma string por linha e terminar com uma linha vazia. A string `ola` devolve `ola->A`.

Os outros utilizadores registam-se no menu inicial e podem submeter depois de o administrador registar um agente do tipo `A`.

Para terminar: `0` no cliente e `Ctrl+C` no servidor e no agente.

### LocalNode

O modo normal (opção `2` no cliente) liga o coordenador diretamente aos agentes. Para usar o plano de dados local:

1. Arrancar um `LocalNode` na mesma máquina dos agentes (um por máquina):

```bash
java -cp out sd.node.LocalNode 9700
```

2. Como administrador, escolher a opção `7` no cliente e registar o agente indicando o host/porto do `LocalNode` e o host/porto reais do agente (ex.: node `localhost:9700`, agente `localhost:9001`, `N=2`).

Nesse modo, o coordenador envia `RUN`/`FETCH`/`DROP` ao `LocalNode` e guarda apenas referências (`taskId:stageId`) aos outputs intermédios. Se duas etapas consecutivas calharem no mesmo nó, o output é passado localmente como referência; caso contrário há fallback para strings enviadas pelo coordenador.

### Problemas comuns

| Mensagem | Causa e solução |
|---|---|
| `agent.jar needs Java 25 or newer` | O Java ativo é antigo: mudar para o JDK 25. |
| `UnsupportedClassVersionError` | Compilado com um Java mais recente do que o usado para executar: usar o mesmo nos dois. |
| `Connection refused` | O servidor ainda não está a correr. |
| `Cannot connect to agent at ...` | O agente não está a correr, ou o host/porto está errado. |
| `No agents of that type` | Ainda não há agentes do tipo `A` registados: registar um como administrador. |
| `Address already in use` | O porto está ocupado: fechar o processo anterior ou usar outro porto. |
