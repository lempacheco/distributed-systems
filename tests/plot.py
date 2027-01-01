"""Joins the CSV files of all machines and draws one figure per test, with one series per machine.

Usage: python3 tests/plot.py [results directory]
Points and bars are the median of the repetitions; the error bars go from the minimum to the maximum.
"""
import csv
import sys
from pathlib import Path
from statistics import median

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt

COLORS = ["#257de0", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#008a17", "#6a4ce2", "#ec4647"]
MARKERS = ["o", "s", "^", "D", "v", "P", "X", "*"]
INK, MUTED, GRID = "#191919", "#666666", "#e4e4e4"

MEDIAN = ("median_ms", "Latência mediana (ms)")
P95 = ("p95_ms", "Latência p95 (ms)")
THROUGHPUT = ("throughput_tasks_s", "Débito (tarefas/s)")

# test: (title, x axis label, configurations in order, panels)
TESTS = {
    "scalability": ("Escalabilidade", "Número de clientes", ["1", "10", "50", "100"],
                    [THROUGHPUT, MEDIAN, P95]),
    "workload": ("Tipo de carga", "Grafo", ["chain", "wide"], [MEDIAN, P95]),
    "robustness": ("Robustez", "Clientes que não leem respostas", ["0", "1", "5", "10"], [MEDIAN, P95]),
}
LABELS = {"chain": "cadeia", "wide": "largo"}


def load(directory):
    rows = []
    for path in sorted(directory.glob("*.csv")):
        with path.open(newline="") as f:
            rows.extend(csv.DictReader(f))
    return rows


def summary(rows, test, machine, config, column):
    """(median, minimum, maximum) of the repetitions, or None if not measured."""
    values = [float(r[column]) for r in rows
              if (r["test"], r["machine"], r["config"]) == (test, machine, config)]
    return (median(values), min(values), max(values)) if values else None


def draw_panel(ax, rows, test, machines, configs, column):
    bars = test == "workload"
    width = 0.8 / len(machines)
    for i, machine in enumerate(machines):
        points = []
        for j, config in enumerate(configs):
            s = summary(rows, test, machine, config, column)
            if s:
                x = j + (i - (len(machines) - 1) / 2) * width if bars else int(config)
                points.append((x, *s))
        if not points:
            continue
        xs, mids, lows, highs = zip(*points)
        errors = [[m - lo for m, lo in zip(mids, lows)], [hi - m for m, hi in zip(mids, highs)]]
        color = COLORS[i]
        if bars:
            ax.bar(xs, mids, min(width * 0.92, 0.3), color=color, label=machine)
            ax.errorbar(xs, mids, errors, fmt="none", ecolor=INK, elinewidth=1, capsize=3)
            for x, mid, high in zip(xs, mids, highs):
                ax.annotate(f"{mid:.3g}", (x, high), xytext=(0, 4), textcoords="offset points",
                            ha="center", fontsize=8, color=INK)
        else:
            ax.errorbar(xs, mids, errors, color=color, marker=MARKERS[i], markersize=7, linewidth=2,
                        elinewidth=1, capsize=3, markeredgecolor="white", label=machine)
    if bars:
        ax.set_xticks(range(len(configs)), [LABELS[c] for c in configs])
        ax.set_xlim(-0.6, len(configs) - 0.4)
    else:
        ax.set_xticks([int(c) for c in configs])


def draw(rows, test, machines, output):
    title, xlabel, configs, panels = TESTS[test]
    fig, axes = plt.subplots(1, len(panels), figsize=(4.2 * len(panels), 3.8), layout="constrained")
    for ax, (column, label) in zip(axes, panels):
        draw_panel(ax, rows, test, machines, configs, column)
        ax.set_title(label, fontsize=10, color=INK, loc="left")
        ax.set_xlabel(xlabel, color=MUTED)
        ax.set_ylim(bottom=0)
        ax.margins(y=0.12)
        ax.grid(axis="y", color=GRID, linewidth=0.8)
        ax.set_axisbelow(True)
        ax.tick_params(colors=MUTED, length=0)
        for side in ("top", "right", "left"):
            ax.spines[side].set_visible(False)
        ax.spines["bottom"].set_color(GRID)
    fig.suptitle(title, color=INK, fontweight="bold")
    handles = {}
    for ax in axes:
        for handle, name in zip(*ax.get_legend_handles_labels()):
            handles.setdefault(name, handle)
    fig.legend(handles.values(), handles.keys(), loc="outside lower center", ncols=4, frameon=False)
    fig.savefig(output, dpi=200)
    plt.close(fig)
    print(f"Saved {output}")


def main():
    directory = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent / "results"
    rows = load(directory)
    if not rows:
        sys.exit(f"no CSV files with results in {directory}")
    machines = sorted({r["machine"] for r in rows})  # same color for a machine in every figure
    if len(machines) > len(COLORS):
        sys.exit(f"at most {len(COLORS)} machines are supported, found {len(machines)}")
    for test in TESTS:
        if any(r["test"] == test for r in rows):
            draw(rows, test, machines, directory / f"{test}.png")
        else:
            print(f"No results for {test}, skipped")


if __name__ == "__main__":
    main()
