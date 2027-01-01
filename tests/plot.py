"""Joins the CSV files of all machines and draws one figure per test, with the machines side by side.

Usage: python3 tests/plot.py [results directory]
Each bar is the median of the repetitions; the error bars go from the minimum to the maximum.
"""
import csv
import sys
from pathlib import Path
from statistics import median

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt

COLORS = ["#257de0", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#008a17", "#6a4ce2", "#ec4647"]
INK, MUTED, GRID = "#191919", "#666666", "#e4e4e4"

CLIENTS = [(c, c, "submit") for c in ("1", "5", "10", "25", "50", "100")]
SILENT = [(c, c, "submit") for c in ("0", "1", "5", "10")]
GRAPHS = [("cadeia", "chain", "submit"), ("largo", "wide", "submit"), ("mistura\n(submissões)", "mix", "submit")]
STATUS = [("mistura\n(consultas)", "mix", "status")]

# test: (title, x axis, panels); panel: (title, column, groups); group: (label, config, operation)
TESTS = {
    "scalability": ("Escalabilidade (agentes sem atraso)", "Número de clientes", [
        ("Débito (tarefas/s)", "throughput_per_s", CLIENTS),
        ("Latência p95 (ms)", "p95_ms", CLIENTS)]),
    "workload": ("Tipo de carga (4 clientes, agentes com 5 ms)", "", [
        ("Latência mediana das tarefas (ms)", "median_ms", GRAPHS),
        ("Latência mediana das consultas (ms)", "median_ms", STATUS)]),
    "robustness": ("Robustez (1 cliente normal, agentes com 5 ms)", "Clientes que não leem as respostas", [
        ("Latência mediana (ms)", "median_ms", SILENT),
        ("Latência p95 (ms)", "p95_ms", SILENT)]),
}


def load(directory):
    """Rows by (machine, test, config, operation), and the legend text of each machine."""
    data, labels, commits = {}, {}, {}
    for path in sorted(directory.glob("*.csv")):
        with path.open(newline="", encoding="utf-8") as f:
            reader = csv.DictReader(f)
            if "agent_delay_ms" not in (reader.fieldnames or []):
                print(f"Skipped {path}: not a file from Benchmark")
                continue
            for r in reader:
                key = (r["machine"], r["test"], r["config"], r["operation"])
                data.setdefault(key, []).append(r)
                labels[r["machine"]] = f"{r['machine']}: {r['cpu']}, {r['cores']} CPU, {r['ram_gb']} GB, {r['os']}"
                commits[r["machine"]] = r["commit"]
    if len(set(commits.values())) > 1:
        print(f"WARNING: the machines did not run the same commit: {commits}")
    return data, labels


def draw_panel(ax, data, machines, colors, test, xlabel, panel):
    title, column, groups = panel
    width = 0.84 / len(machines)
    dense = len(machines) * len(groups) > 10
    for i, machine in enumerate(machines):
        for x, (_, config, operation) in enumerate(groups):
            values = [float(r[column]) for r in data.get((machine, test, config, operation), [])]
            if not values:
                continue
            mid, low, high = median(values), min(values), max(values)
            position = x + (i - (len(machines) - 1) / 2) * width
            ax.bar(position, mid, min(width * 0.92, 0.4), color=colors[machine])
            ax.errorbar(position, mid, [[mid - low], [high - mid]], ecolor=INK, elinewidth=1, capsize=2)
            ax.annotate(f"{mid:.0f}" if mid >= 100 else f"{mid:.3g}", (position, high), xytext=(0, 4),
                        textcoords="offset points", ha="center", fontsize=6.5 if dense else 8,
                        rotation=90 if dense else 0, color=INK)
    ax.set_xticks(range(len(groups)), [label for label, _, _ in groups])
    ax.set_xlim(-0.6, len(groups) - 0.4)
    ax.set_title(title, fontsize=10, color=INK, loc="left")
    ax.set_xlabel(xlabel, color=MUTED)
    ax.margins(y=0.16)
    ax.set_ylim(bottom=0)
    ax.grid(axis="y", color=GRID, linewidth=0.8)
    ax.set_axisbelow(True)
    ax.tick_params(colors=MUTED, length=0)
    for side in ("top", "right", "left"):
        ax.spines[side].set_visible(False)
    ax.spines["bottom"].set_color(GRID)


def draw(data, labels, colors, test, output):
    title, xlabel, panels = TESTS[test]
    machines = [m for m in colors if any(key[:2] == (m, test) for key in data)]
    fig, axes = plt.subplots(1, len(panels), figsize=(12, 4.6), layout="constrained",
                             width_ratios=[len(p[2]) + 0.4 for p in panels])
    for ax, panel in zip(axes, panels):
        draw_panel(ax, data, machines, colors, test, xlabel, panel)
    fig.suptitle(title, color=INK, fontweight="bold")
    handles = [plt.Rectangle((0, 0), 1, 1, color=colors[m]) for m in machines]
    fig.legend(handles, [labels[m] for m in machines], loc="outside lower center", ncols=2, frameon=False, fontsize=8)
    fig.savefig(output, dpi=180)
    plt.close(fig)
    print(f"Saved {output}")


def main():
    directory = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent / "results"
    data, labels = load(directory)
    if not data:
        sys.exit(f"no results in {directory}")
    if len(labels) > len(COLORS):
        sys.exit(f"at most {len(COLORS)} machines are supported, found {len(labels)}")
    colors = dict(zip(sorted(labels), COLORS))  # a machine keeps its color in every figure
    for test in TESTS:
        if any(key[1] == test for key in data):
            draw(data, labels, colors, test, directory / f"{test}.png")
        else:
            print(f"No results for {test}, skipped")


if __name__ == "__main__":
    main()
