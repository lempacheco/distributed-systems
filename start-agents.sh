#!/usr/bin/env bash
#
# Launches several agents (agent.jar) at once.
#
# Usage:
#   ./start-agents.sh                      # default: A:9001:2 B:9002:2 C:9003:2
#   ./start-agents.sh A:9001:3 B:9002:1    # TYPE:PORT:N for each agent
#
# Each agent's output goes to logs/agent-<TYPE>-<PORT>.log
# Press Ctrl+C to stop all agents.

set -u

DIR="$(cd "$(dirname "$0")" && pwd)"
JAR="$DIR/agents/agent.jar"
LOG_DIR="$DIR/logs"

if [ ! -f "$JAR" ]; then
    echo "error: agent.jar not found in $DIR/agents (download it from eLearning)" >&2
    exit 1
fi

if ! command -v java >/dev/null 2>&1; then
    echo "error: java is not installed or not in PATH" >&2
    exit 1
fi

# agent.jar was compiled with Java 25 (class file version 69)
JAVA_MAJOR="$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
if [ -z "$JAVA_MAJOR" ] || [ "$JAVA_MAJOR" -lt 25 ]; then
    echo "error: agent.jar needs Java 25 or newer, found: ${JAVA_MAJOR:-unknown}" >&2
    exit 1
fi

if [ "$#" -eq 0 ]; then
    set -- A:9001:2 B:9002:2 C:9003:2
fi

mkdir -p "$LOG_DIR"

PIDS=()
LOGS=()

stop_all() {
    echo
    echo "stopping agents..."
    for pid in "${PIDS[@]}"; do
        kill "$pid" 2>/dev/null
    done
    wait 2>/dev/null
    echo "all agents stopped"
    exit "${1:-0}"
}
trap stop_all INT TERM

for spec in "$@"; do
    IFS=: read -r TYPE PORT N <<< "$spec"

    if [ -z "${TYPE:-}" ] || ! [[ "${PORT:-}" =~ ^[0-9]+$ ]] || ! [[ "${N:-}" =~ ^[0-9]+$ ]]; then
        echo "error: invalid agent '$spec' (expected TYPE:PORT:N, e.g. A:9001:2)" >&2
        stop_all 1
    fi

    LOG="$LOG_DIR/agent-$TYPE-$PORT.log"
    java -jar "$JAR" "$TYPE" "$PORT" "$N" > "$LOG" 2>&1 &
    PIDS+=("$!")
    LOGS+=("$LOG")
    echo "agent $TYPE on port $PORT (N=$N)  pid=$!  log=logs/agent-$TYPE-$PORT.log"
done

# Give the agents a moment to start, then check none died (e.g. port in use)
sleep 1
for i in "${!PIDS[@]}"; do
    if ! kill -0 "${PIDS[$i]}" 2>/dev/null; then
        echo "error: an agent failed to start, its log says:" >&2
        cat "${LOGS[$i]}" >&2
        stop_all 1
    fi
done

echo
echo "${#PIDS[@]} agent(s) running. Press Ctrl+C to stop them all."
wait
