# Testes de desempenho

Requisitos: JDK 25, `agents/agent.jar` e, para os gráficos, Python 3. Correr tudo na **raiz do projeto**.

**1. Compilar**

```bash
javac -encoding UTF-8 -d out $(find src tests -name "*.java")
```

**2. Arrancar o servidor** (porto, T, LC, LI; limites altos para nenhuma tarefa bloquear)

```bash
java -cp out sd.server.Server 12345 1 1000000000 1000000000
```

**3. Arrancar os agentes**, noutro terminal. Não os registes: o Runner regista-os e remove-os em cada teste.

```bash
# testes 1 e 3
./start-agents.sh A:9001:4 B:9002:4 C:9003:4
# teste 2 (10 ms por etapa)
bash -c 'trap "kill 0" INT; for a in "A 9101" "B 9102" "C 9103"; do java -cp out SlowAgent $a 4 & done; wait'
```

**4. Correr os testes**, noutro terminal, e escolher no menu: 1 (escalabilidade), 2 (tipo de carga) ou 3 (robustez)

```bash
java -cp out Runner <maquina> [host] [porto]
```

`<maquina>` é o nome do computador nos gráficos (ex.: `pc_leticia`), diferente para cada pessoa. Fecha os outros programas durante a medição. Para só experimentar, acrescenta `--quick` (1/20 das tarefas, grava em `tests/results/quick/`).

**5. Partilhar os resultados:** cada pessoa faz commit do seu CSV. Repetir um teste substitui só as linhas desse teste.

```bash
git add tests/results/<maquina>.csv
```

**6. Gerar os gráficos**, com os CSV de todos em `tests/results/` (não fazer commit de `.venv/`)

```bash
python3 -m venv .venv && .venv/bin/pip install matplotlib   # só na primeira vez
.venv/bin/python tests/plot.py
```

Cria um PNG por teste na mesma pasta: mediana das 3 repetições, com barras de erro do mínimo ao máximo.

**Se falhar:** `already has agents registered` → reiniciar o servidor; `token limits too low` → passo 2; `Cannot connect to agent` → passo 3; não avança → confirmar que os agentes têm N = 4.
