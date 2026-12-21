#!/usr/bin/env python3
"""Compares two sets of JMH result files: which benchmarks got slower or faster.

Used by benchmark-compare.sh, but also works on its own:

    scripts/benchmark-compare.py --base old-1.json old-2.json --head new-1.json new-2.json

Each fork (each start of Java) gives one time: the median of its measured iterations, so one disturbed
iteration (the computer went to sleep, say) does not count. Forks differ more than iterations, because
the JIT sometimes compiles worse in one of them, so the forks are what is compared.

A benchmark is reported as slower only when both:
- the median of the head forks is more than the threshold above the median of the base forks, and
- a one-sided Mann-Whitney test says the head forks are slower with p < 0.01. With 5 forks of each, that
  needs every head fork to be slower than every base fork; with more forks, a few may overlap.
Otherwise a big change is reported as "noise?" (or "few forks" with fewer than 5): run again with more forks.

Exit status: 0 if nothing got slower, 1 if something got slower or failed.
"""

import argparse
import functools
import json
import platform
import statistics
import sys


def load(files):
    """Maps (benchmark, params) to the list of fork medians, over all files."""
    results, info = {}, {}
    for name in files:
        try:
            with open(name) as f:
                runs = json.load(f)
        except (OSError, ValueError):
            continue  # a run that crashed before writing results
        for run in runs:
            key = (run["benchmark"], tuple(sorted(run.get("params", {}).items())))
            metric = run["primaryMetric"]
            forks = [statistics.median(it) for it in metric["rawData"] if it]
            entry = results.setdefault(key, {"forks": [], "unit": metric["scoreUnit"], "mode": run["mode"]})
            entry["forks"].extend(forks)
            info = {"jdk": run.get("jdkVersion", "?"), "vm": run.get("vmName", "?")}
    return results, info


def short(benchmark):
    # org.geolatte.geom.benchmark.OverlayBenchmark.geolatteIntersection -> Overlay.geolatteIntersection
    cls, method = benchmark.rsplit(".", 2)[-2:]
    return cls.removesuffix("Benchmark") + "." + method


def number(x):
    return f"{x:.3g}" if x < 1000 else f"{x:,.0f}"


def p_greater(xs, ys):
    """One-sided exact Mann-Whitney test: the chance that xs beat ys in this many pairs or more, if both come from
    the same distribution."""
    m, n = len(xs), len(ys)
    # pairs with x > y; ties count half, so doubled to stay an integer
    u2 = sum(2 if x > y else 1 if x == y else 0 for x in xs for y in ys)
    total = sum(ways(m, n, u) for u in range(m * n + 1))
    return sum(ways(m, n, u) for u in range(m * n + 1) if 2 * u >= u2) / total


@functools.lru_cache(maxsize=None)
def ways(i, j, u):
    """Number of orderings of i xs and j ys in which exactly u (x, y) pairs have x > y."""
    if u < 0:
        return 0
    if i == 0 or j == 0:
        return 1 if u == 0 else 0
    # the largest element is an x (beating all j ys) or a y (beating nothing)
    return ways(i - 1, j, u - j) + ways(i, j - 1, u)


MIN_FORKS = 5
P_VALUE = 0.01


def verdict(base, head, mode, threshold):
    """Returns (change in percent, positive = worse; verdict)."""
    b, h = statistics.median(base), statistics.median(head)
    if mode == "thrpt":  # higher is better
        change = (b / h - 1) * 100
        worse, better = p_greater(base, head), p_greater(head, base)
    else:
        change = (h / b - 1) * 100
        worse, better = p_greater(head, base), p_greater(base, head)
    if abs(change) <= threshold:
        return change, ""
    if min(len(base), len(head)) < MIN_FORKS:
        return change, "few forks"
    if change > 0:
        return change, "SLOWER" if worse < P_VALUE else "noise?"
    return change, "faster" if better < P_VALUE else "noise?"


def main():
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--base", nargs="+", required=True, help="JMH JSON files of the old version")
    p.add_argument("--head", nargs="+", required=True, help="JMH JSON files of the new version")
    p.add_argument("--threshold", type=float, default=5, help="changes below this percentage are ignored")
    p.add_argument("--base-label", default="base")
    p.add_argument("--head-label", default="head")
    p.add_argument("--report", help="also write the table to this Markdown file")
    a = p.parse_args()

    base, info = load(a.base)
    head, _ = load(a.head)
    if not base or not head:
        print(f"No results for {a.base_label if not base else a.head_label}: see the logs", file=sys.stderr)
        return 1

    rows, bad = [], 0
    for key in sorted(set(base) | set(head)):
        name = short(key[0])
        params = " ".join(f"{k}={v}" for k, v in key[1])
        if key not in head or key not in base:
            missing = a.head_label if key not in head else a.base_label
            rows.append((name, params, "", "", "", f"FAILED in {missing}"))
            bad += 1
            continue
        b, h = base[key], head[key]
        change, word = verdict(b["forks"], h["forks"], b["mode"], a.threshold)
        bad += word == "SLOWER"
        unit = b["unit"]
        rows.append((name, params,
                     f"{number(statistics.median(b['forks']))} {unit}",
                     f"{number(statistics.median(h['forks']))} {unit}",
                     f"{change:+.1f}%", word))

    forks_b = min((len(v["forks"]) for v in base.values()), default=0)
    forks_h = min((len(v["forks"]) for v in head.values()), default=0)
    header = ("Benchmark", "Parameters", a.base_label, a.head_label, "Change", "")
    lines = [
        f"# {a.base_label} vs {a.head_label}",
        "",
        f"Java {info.get('jdk', '?')} ({info.get('vm', '?')}) on {platform.node() or 'this computer'}, "
        f"at least {forks_b} forks for {a.base_label} and {forks_h} for {a.head_label}. "
        f"Positive change = worse. Changes under {a.threshold:g}% are ignored; "
        f"\"noise?\" means the forks of both versions overlap too much to be sure; \"few forks\" means there were "
        f"fewer than {MIN_FORKS} forks of a version to tell.",
        "",
        "| " + " | ".join(header) + " |",
        "|" + "---|" * len(header),
    ]
    lines += ["| " + " | ".join(r) + " |" for r in rows]
    report = "\n".join(lines) + "\n"

    if a.report:
        with open(a.report, "w") as f:
            f.write(report)

    # Plain aligned table for the terminal.
    widths = [max(len(str(r[i])) for r in [header] + rows) for i in range(len(header))]
    for r in [header] + rows:
        print("  ".join(str(c).ljust(w) if i < 2 else str(c).rjust(w) if i < 5 else str(c)
                        for i, (c, w) in enumerate(zip(r, widths))).rstrip())
    if a.report:
        print(f"\nReport: {a.report}")
    print(f"\n{bad} slower or failed" if bad else "\nNothing got slower")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
