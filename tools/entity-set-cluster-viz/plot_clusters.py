#!/usr/bin/env python3
"""Top-down X–Z plots for EntitySetBootstrap JSON exported by JUnit."""
from __future__ import annotations

import json
import math
from pathlib import Path

import matplotlib.pyplot as plt
from matplotlib.patches import Circle

SCRIPT_DIR = Path(__file__).resolve().parent
OUTPUT_DIR = SCRIPT_DIR / "output"
JSON_DIR = OUTPUT_DIR


def _palette(n: int):
    cmap = plt.get_cmap("tab10")
    return [cmap(i % 10) for i in range(max(n, 1))]


def plot_scenario(data: dict, png_path: Path, title: str | None = None) -> None:
    entities = data["entities"]
    sets = data.get("sets", [])
    colors = _palette(len(sets) + 1)

    fig, ax = plt.subplots(figsize=(8, 8), dpi=120)
    ax.set_aspect("equal")
    ax.set_xlabel("X")
    ax.set_ylabel("Z")
    ax.grid(True, alpha=0.25)
    ax.set_title(title or data.get("scenario", png_path.stem))

    set_colors = {s["index"]: colors[i % len(colors)] for i, s in enumerate(sets)}

    for ent in entities:
        idx = ent.get("setIndex")
        color = set_colors.get(idx, (0.5, 0.5, 0.5, 0.6)) if idx is not None else (0.5, 0.5, 0.5, 0.6)
        ax.scatter(ent["x"], ent["z"], c=[color], s=36, edgecolors="k", linewidths=0.4, zorder=3)

    for s in sets:
        cx, cz = s["centerX"], s["centerZ"]
        r = max(s.get("radius", 0.1), 0.1)
        color = set_colors[s["index"]]
        circ = Circle((cx, cz), r, fill=False, linestyle="--", linewidth=1.2, edgecolor=color, alpha=0.85)
        ax.add_patch(circ)
        ax.scatter([cx], [cz], marker="x", c=[color], s=60, linewidths=1.5, zorder=4)
        if "repX" in s:
            ax.scatter([s["repX"]], [s["repZ"]], marker="*", c=[color], s=120, edgecolors="k", linewidths=0.3, zorder=5)

    if entities:
        xs = [e["x"] for e in entities]
        zs = [e["z"] for e in entities]
        pad = 4.0
        ax.set_xlim(min(xs) - pad, max(xs) + pad)
        ax.set_ylim(min(zs) - pad, max(zs) + pad)

    fig.tight_layout()
    png_path.parent.mkdir(parents=True, exist_ok=True)
    fig.savefig(png_path, bbox_inches="tight")
    plt.close(fig)


def plot_tracker(data: dict, png_path: Path) -> None:
    ticks = data.get("ticks", [])
    if not ticks:
        return
    n = len(ticks)
    cols = min(4, n)
    rows = math.ceil(n / cols)
    fig, axes = plt.subplots(rows, cols, figsize=(4 * cols, 4 * rows), dpi=110)
    if n == 1:
        axes = [axes]
    else:
        axes = list(axes.flatten())

    for i, tick_data in enumerate(ticks):
        ax = axes[i]
        entities = tick_data["entities"]
        sets = tick_data.get("sets", [])
        set_colors = {s["index"]: plt.get_cmap("tab10")(j % 10) for j, s in enumerate(sets)}
        for ent in entities:
            idx = ent.get("setIndex")
            color = set_colors.get(idx, (0.6, 0.6, 0.6, 1.0))
            ax.scatter(ent["x"], ent["z"], c=[color], s=28, edgecolors="k", linewidths=0.3)
        for s in sets:
            color = set_colors[s["index"]]
            circ = Circle(
                (s["centerX"], s["centerZ"]),
                max(s.get("radius", 0.1), 0.1),
                fill=False,
                linestyle="--",
                linewidth=0.9,
                edgecolor=color,
            )
            ax.add_patch(circ)
        ax.set_aspect("equal")
        ax.set_title(f"tick {tick_data.get('tick', i)} ({tick_data.get('setCount', len(sets))} sets)")
        ax.grid(True, alpha=0.2)

    for j in range(len(ticks), len(axes)):
        axes[j].axis("off")

    fig.suptitle(data.get("scenario", "tracker-smoke"), fontsize=12)
    fig.tight_layout()
    png_path.parent.mkdir(parents=True, exist_ok=True)
    fig.savefig(png_path, bbox_inches="tight")
    plt.close(fig)


def main() -> None:
    scenarios = [
        "dense-triple-piles",
        "mega-pile",
        "sparse-chain",
    ]
    for name in scenarios:
        json_path = JSON_DIR / f"{name}.json"
        if not json_path.is_file():
            print(f"skip missing {json_path}")
            continue
        with json_path.open(encoding="utf-8") as f:
            data = json.load(f)
        plot_scenario(data, OUTPUT_DIR / f"{name}.png", title=name)

    tracker_json = JSON_DIR / "tracker-smoke.json"
    if tracker_json.is_file():
        with tracker_json.open(encoding="utf-8") as f:
            plot_tracker(json.load(f), OUTPUT_DIR / "tracker-smoke.png")

    print(f"Wrote PNGs under {OUTPUT_DIR}")


if __name__ == "__main__":
    main()