#!/usr/bin/env bash
#
# Builds and runs the benchmarks. See docs/benchmarks.md.
#
# Usage:
#   scripts/benchmark.sh [--quick] [--geom-jar <jar>] [JMH arguments]
#
#   --quick           only check that every benchmark runs (small shapes, one
#                     short run each; the times mean nothing)
#   --geom-jar <jar>  time this geolatte-geom jar instead of the current code
#   --output <file>   write the JSON results to this file
#   --no-build        do not build first (used by benchmark-compare.sh)
#
# Examples:
#   scripts/benchmark.sh --quick
#   scripts/benchmark.sh Overlay -p n=1000
#   scripts/benchmark.sh Overlay.*geolatte -prof gc
#
# The results are also written to benchmarks/target/results/<time>-<commit>.json.

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
QUICK=0
GEOM_JAR=""
OUTPUT=""
BUILD=1

while [[ $# -gt 0 ]]; do
    case "$1" in
        --quick) QUICK=1; shift ;;
        --geom-jar) GEOM_JAR="$(realpath "${2:?--geom-jar needs a file}")"; shift 2 ;;
        --output) OUTPUT="${2:?--output needs a file}"; shift 2 ;;
        --no-build) BUILD=0; shift ;;
        -h|--help) awk 'NR > 2 && !/^#/ {exit} NR > 2 {sub(/^# ?/, ""); print}' "$0"; exit 0 ;;
        *) break ;;
    esac
done
[[ -z "$GEOM_JAR" || -f "$GEOM_JAR" ]] || { echo "No such file: $GEOM_JAR" >&2; exit 1; }

# -am builds geolatte-geom as well, so the current code is timed
[[ $BUILD -eq 0 ]] || (cd "$ROOT" && mvn -q -P benchmark -pl benchmarks -am -DskipTests package)

TARGET="$ROOT/benchmarks/target"
CP="$TARGET/$(basename "$(ls "$TARGET"/geolatte-benchmarks-*.jar)")"
for jar in "$TARGET"/lib/*.jar; do
    case "$(basename "$jar")" in
        geolatte-geom-*) CP="$CP:${GEOM_JAR:-$jar}" ;;
        *) CP="$CP:$jar" ;;
    esac
done

ARGS=()
if [[ $QUICK -eq 1 ]]; then
    # -foe: fail when a benchmark fails
    ARGS+=(-f 1 -wi 0 -i 1 -r 100ms -p n=1000 -foe true)
fi

mkdir -p "$TARGET/results"
COMMIT="$(git -C "$ROOT" describe --always --dirty 2>/dev/null || echo unknown)"
[[ -z "$GEOM_JAR" ]] || COMMIT="$(basename "$GEOM_JAR" .jar)"
RESULT="${OUTPUT:-$TARGET/results/$(date +%Y%m%d-%H%M%S)-$COMMIT.json}"

java -cp "$CP" org.openjdk.jmh.Main "${ARGS[@]}" -rf json -rff "$RESULT" "$@"
echo "Results: $RESULT"
