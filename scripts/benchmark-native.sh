#!/usr/bin/env bash
#
# Times GEOS and CGAL on the same shapes as the Java benchmarks, in Docker. See docs/benchmarks.md.
#
# Usage:
#   scripts/benchmark-native.sh [--quick] [Google Benchmark options]
#
#   --quick   only the cases of 1000 vertices, one short run each (the times mean nothing)
#
# Examples:
#   scripts/benchmark-native.sh --quick
#   scripts/benchmark-native.sh --benchmark_filter=Overlay
#   scripts/benchmark-native.sh --benchmark_filter='/n:1000/'
#
# The results are written to benchmarks/target/results/<time>-native.json. To put them next to the Java results:
#   scripts/benchmark-table.py benchmarks/target/results/<java>.json benchmarks/target/results/<time>-native.json

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
QUICK=0
case "${1:-}" in
    --quick) QUICK=1; shift ;;
    -h|--help) awk 'NR > 2 && !/^#/ {exit} NR > 2 {sub(/^# ?/, ""); print}' "$0"; exit 0 ;;
esac

TARGET="$ROOT/benchmarks/target"
IMAGE=geolatte-native-bench

# The shapes, written by the Java code so that both sides get exactly the same input
(cd "$ROOT" && mvn -q -P benchmark -pl benchmarks -am -DskipTests package)
CP="$(ls "$TARGET"/geolatte-benchmarks-*.jar):$(ls "$TARGET"/lib/*.jar | paste -sd:)"
SHAPES="$TARGET/shapes"
[[ $QUICK -eq 0 ]] || SHAPES="$TARGET/shapes-quick"
rm -rf "$SHAPES"
java -cp "$CP" org.geolatte.geom.benchmark.ExportShapes "$SHAPES" $([[ $QUICK -eq 1 ]] && echo quick)

docker build -q -t "$IMAGE" "$ROOT/benchmarks/native" >/dev/null

ARGS=()
if [[ $QUICK -eq 1 ]]; then
    ARGS+=(--benchmark_min_time=0.01s)
else
    # Repetitions in random order, so slow drift of the computer hits all libraries alike
    ARGS+=(--benchmark_min_warmup_time=1 --benchmark_min_time=1s --benchmark_repetitions=5
           --benchmark_enable_random_interleaving=true --benchmark_report_aggregates_only=false)
fi

mkdir -p "$TARGET/results"
RESULT="$(date +%Y%m%d-%H%M%S)-native.json"
docker run --rm --user "$(id -u):$(id -g)" \
    -v "$SHAPES:/shapes:ro" -v "$TARGET/results:/results" \
    "$IMAGE" /shapes "${ARGS[@]}" --benchmark_out="/results/$RESULT" --benchmark_out_format=json "$@"
echo "Results: $TARGET/results/$RESULT"
