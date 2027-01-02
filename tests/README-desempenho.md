# Testes de desempenho

Um só programa arranca o servidor e os agentes, corre os três testes e termina tudo no fim. Demora cerca de 10 minutos.

| Teste | O que varia | O que se mede |
|---|---|---|
| Escalabilidade | 1, 5, 10, 25, 50 e 100 clientes | débito e p95 |
| Tipo de carga | cadeia, grafo largo, mistura com 10% de consultas de estado | latência mediana |
| Robustez | 0, 1, 5 e 10 clientes que nunca leem as respostas | latência de um cliente normal |

## Correr

É preciso o JDK 25. Na raiz do projeto (em Windows, no Git Bash):

```bash
javac -encoding UTF-8 -d out $(find src tests -name "*.java")
java -cp out Benchmark <maquina>
```

`<maquina>` é o nome do computador nos gráficos (ex.: `pc_leticia`), diferente para cada pessoa. Para experimentar primeiro, em menos de 1 minuto, acrescentar `--quick`.

Para os resultados serem comparáveis:

- usar todos o mesmo commit, sem alterações em `src/`;
- ligar o portátil à corrente e fechar os outros programas;
- não usar o computador até acabar.

## Resultados

Ficam em `tests/results/<maquina>.csv`. Cada pessoa faz commit do seu:

```bash
git add tests/results/<maquina>.csv
```

Se houver um erro ou uma resposta errada, aparece `TEST INVALID`, esse teste não conta e o resto fica em `tests/results/incomplete/`. Ver a causa em `logs/benchmark-*.log` e correr de novo.

## Gráficos

Com os CSV de todos em `tests/results/` (Python 3; não fazer commit de `.venv/`):

```bash
python3 -m venv .venv && .venv/bin/pip install matplotlib   # só na primeira vez
.venv/bin/python tests/plot.py
```

Em Windows, usar `python` e `.venv/Scripts/` em vez de `python3` e `.venv/bin/`.

Cria `scalability.png`, `workload.png` e `robustness.png` na mesma pasta. Cada barra é a mediana das 3 repetições, e as barras de erro vão do mínimo ao máximo.


## Testes da funcionalidade 8 (LocalNode)

Depois de compilar `src` e `tests`:

```bash
javac -encoding UTF-8 -d out $(find src tests -name "*.java")
java -cp out NodeTest
java -cp out NodeBenchmark
```

- `NodeTest` arranca servidor, `LocalNode`(s) e agentes de teste e cobre modo node, refs, fallback entre nós, fan-in misto, tokens, clientes concorrentes, remoção, desconexão/`DROP` e falha do `LocalNode`.
- `NodeBenchmark [chars_por_string]` compara uma cadeia `A -> B -> A -> B` em modo direto, node no mesmo nó e node entre dois nós (por omissão, 4 strings de 8192 caracteres).
