#!/usr/bin/env python3
"""Puts the times of GeoLatte, JTS, GEOS and CGAL side by side.

    scripts/benchmark-table.py <result files>... [--report table.md]

Reads JMH result files (from benchmark.sh) and Google Benchmark result files (from benchmark-native.sh). The
benchmarks are matched by name: OverlayBenchmark.jtsIntersection with n=1000 and shape=SMOOTH goes in the same row as
OverlayBenchmark.geosIntersection/n:1000/shape:SMOOTH. Each time is the median over forks or repetitions.

The last column divides the time of GeoLatte by that of the fastest other library: above 1 means GeoLatte is slower.
"""

import argparse
import json
import re
import statistics
import sys

LIBRARIES = ["geolatte", "jts", "geos", "cgal"]
NAMES = {"geolatte": "GeoLatte", "jts": "JTS", "geos": "GEOS", "cgal": "CGAL"}
SECONDS = {"ns": 1e-9, "us": 1e-6, "ms": 1e-3, "s": 1.0}


def split(cls, method):
    """OverlayBenchmark, jtsIntersection -> (Overlay.Intersection, jts)"""
    for lib in LIBRARIES:
        if method.startswith(lib):
            op = method[len(lib):]
            return cls.removesuffix("Benchmark") + ("." + op[0].lower() + op[1:] if op else ""), lib
    return None, None


def jmh(runs, times):
    for run in runs:
        cls, method = run["benchmark"].rsplit(".", 2)[-2:]
        op, lib = split(cls, method)
        if not op:
            continue
        metric = run["primaryMetric"]
        unit = metric["scoreUnit"].split("/")[0]
        if run["mode"] != "avgt" or unit not in SECONDS:
            continue
        forks = [statistics.median(it) * SECONDS[unit] for it in metric["rawData"] if it]
        params = tuple(sorted(run.get("params", {}).items()))
        times.setdefault((op, params), {}).setdefault(lib, []).extend(forks)


def google(result, times):
    context = result.get("context", {})
    for run in result["benchmarks"]:
        if run.get("run_type", "iteration") != "iteration" or run.get("error_occurred"):
            continue
        parts = run["run_name"].removesuffix("/real_time").split("/")
        cls, method = parts[0].rsplit(".", 1)
        op, lib = split(cls, method)
        if not op:
            continue
        params = tuple(sorted(tuple(p.split(":", 1)) for p in parts[1:]))
        seconds = run["real_time"] * SECONDS[run["time_unit"]] / run.get("operations", 1)
        times.setdefault((op, params), {}).setdefault(lib, []).append(seconds)
    return {k: context[k] for k in ("geos", "cgal", "compiler") if k in context}


def show(seconds):
    for unit, factor in (("s", 1), ("ms", 1e-3), ("µs", 1e-6), ("ns", 1e-9)):
        if seconds >= factor or unit == "ns":
            value = seconds / factor
            return f"{value:.3g} {unit}" if value < 1000 else f"{value:,.0f} {unit}"


def sort_key(key):
    op, params = key
    return op, tuple((k, int(v) if v.isdigit() else v) for k, v in params)


def main():
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("files", nargs="+")
    p.add_argument("--report", help="also write the table to this Markdown file")
    a = p.parse_args()

    times, versions = {}, {}
    for name in a.files:
        with open(name) as f:
            data = json.load(f)
        if isinstance(data, list):
            jmh(data, times)
            if data:
                versions["Java"] = data[0].get("jdkVersion", "?")
        else:
            versions.update(google(data, times))

    present = [lib for lib in LIBRARIES if any(lib in row for row in times.values())]
    header = ["Benchmark", "Parameters"] + [NAMES[lib] for lib in present] + ["GeoLatte ÷ best other"]
    rows = []
    for key in sorted(times, key=sort_key):
        op, params = key
        row = times[key]
        median = {lib: statistics.median(v) for lib, v in row.items()}
        others = [t for lib, t in median.items() if lib != "geolatte"]
        ratio = ""
        if "geolatte" in median and others:
            r = median["geolatte"] / min(others)
            ratio = f"{r:.0f}×" if r >= 10 else f"{r:.2g}×"
        rows.append([op, " ".join(f"{k}={v}" for k, v in params)]
                    + [show(median[lib]) if lib in median else "–" for lib in present] + [ratio])

    lines = ["Versions: " + ", ".join(f"{k} {v}" for k, v in versions.items()), "",
             "| " + " | ".join(header) + " |", "|" + "---|" * len(header)]
    lines += ["| " + " | ".join(r) + " |" for r in rows]
    if a.report:
        with open(a.report, "w") as f:
            f.write("\n".join(lines) + "\n")

    widths = [max(len(r[i]) for r in [header] + rows) for i in range(len(header))]
    print(lines[0] + "\n")
    for r in [header] + rows:
        print("  ".join(c.ljust(w) if i < 2 else c.rjust(w) for i, (c, w) in enumerate(zip(r, widths))).rstrip())
    return 0


if __name__ == "__main__":
    sys.exit(main())
