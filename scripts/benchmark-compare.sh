#!/usr/bin/env bash
#
# Times two versions of geolatte-geom with the same benchmarks, and shows which got slower or faster.
# See docs/benchmarks.md.
#
# Usage:
#   scripts/benchmark-compare.sh [options] <base> [<head>] [-- JMH arguments]
#
#   <base>, <head>    commits, branches or tags; without <head> the current code (with uncommitted changes) is used
#   --rounds <r>      run base and head <r> times each, taking turns, so slow drift of the computer hits both
#                     equally (default 2)
#   --threshold <p>   smaller changes than <p> percent are not reported as slower or faster (default 5)
#   --with-jts        also run the JTS benchmarks (their times should not change, so this is a check on the computer)
#   --quick           only check that everything runs (the times mean nothing)
#
# The benchmarks themselves always come from the current code, so both versions are measured in the same way.
# Each version must have the methods that the benchmarks call.
#
# Exit status: 0 if nothing got slower, 1 if something got slower or failed, 2 on wrong usage or a build error.
#
# Examples:
#   scripts/benchmark-compare.sh main
#   scripts/benchmark-compare.sh v2.0 main -- Overlay -p n=10000
#   scripts/benchmark-compare.sh --quick HEAD~1
#
# Everything is kept in benchmarks/target/compare/<time>-<base>-vs-<head>/, with the table in report.md.

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROUNDS=2
THRESHOLD=5
WITH_JTS=0
QUICK=()

usage() { awk 'NR > 2 && !/^#/ {exit} NR > 2 {sub(/^# ?/, ""); print}' "$0"; }
fail() { echo "$1" >&2; exit 2; }

REVS=()
while [[ $# -gt 0 ]]; do
    case "$1" in
        --rounds) ROUNDS="${2:?--rounds needs a number}"; shift 2 ;;
        --threshold) THRESHOLD="${2:?--threshold needs a number}"; shift 2 ;;
        --with-jts) WITH_JTS=1; shift ;;
        --quick) QUICK=(--quick); shift ;;
        -h|--help) usage; exit 0 ;;
        --) shift; break ;;
        -*) fail "Unknown option: $1 (JMH arguments go after --)" ;;
        *) REVS+=("$1"); shift ;;
    esac
done
[[ ${#REVS[@]} -ge 1 && ${#REVS[@]} -le 2 ]] || { usage >&2; exit 2; }
[[ "$ROUNDS" =~ ^[1-9][0-9]*$ ]] || fail "--rounds needs a positive number"

COMPARE="$ROOT/benchmarks/target/compare"
JARS="$COMPARE/jars"
mkdir -p "$JARS"

# Builds the geolatte-geom jar of a commit in a temporary worktree, once per commit, and prints its path.
build_jar() {
    local sha jar src
    sha="$(git -C "$ROOT" rev-parse --verify --quiet "$1^{commit}")" || fail "Unknown commit: $1"
    jar="$JARS/$sha.jar"
    if [[ ! -f "$jar" ]]; then
        src="$(mktemp -d)"
        echo "Building geolatte-geom at $1 ($(git -C "$ROOT" rev-parse --short "$sha"))" >&2
        git -C "$ROOT" worktree add --quiet --detach "$src" "$sha"
        if (cd "$src" && mvn -q -pl geom -am -DskipTests -Dmaven.javadoc.skip=true -Dgpg.skip=true package >&2); then
            cp "$(ls "$src"/geom/target/geolatte-geom-*.jar | grep -v -e '-sources' -e '-javadoc' -e '-tests' | head -1)" "$jar"
        fi
        git -C "$ROOT" worktree remove --force "$src"
        [[ -f "$jar" ]] || fail "Could not build geolatte-geom at $1"
    fi
    echo "$jar"
}

label() { git -C "$ROOT" describe --always --tags "$1" 2>/dev/null | tr '/' '_'; }

BASE_JAR="$(build_jar "${REVS[0]}")"
BASE_LABEL="$(label "${REVS[0]}")"
if [[ ${#REVS[@]} -eq 2 ]]; then
    HEAD_JAR="$(build_jar "${REVS[1]}")"
    HEAD_LABEL="$(label "${REVS[1]}")"
else
    HEAD_JAR=""
    HEAD_LABEL="$(git -C "$ROOT" describe --always --tags --dirty | tr '/' '_')"
fi

# The benchmarks of the current code; this also builds the current geolatte-geom for when <head> is not given.
echo "Building the benchmarks" >&2
(cd "$ROOT" && mvn -q -P benchmark -pl benchmarks -am -DskipTests package) || fail "Could not build the benchmarks"

OUT="$COMPARE/$(date +%Y%m%d-%H%M%S)-$BASE_LABEL-vs-$HEAD_LABEL"
mkdir -p "$OUT"

JMH=()
[[ $WITH_JTS -eq 1 ]] || JMH+=(-e '\.jts\w*$')
JMH+=("$@")

run() { # <side> <round> <jar or empty>
    local args=(--no-build "${QUICK[@]}" --output "$OUT/$1-$2.json")
    [[ -z "$3" ]] || args+=(--geom-jar "$3")
    echo "Round $2 of $ROUNDS: $1" >&2
    "$ROOT/scripts/benchmark.sh" "${args[@]}" "${JMH[@]}" > "$OUT/$1-$2.log" 2>&1 \
        || echo "  some benchmarks failed, see $OUT/$1-$2.log" >&2
}

for ((r = 1; r <= ROUNDS; r++)); do
    # Take turns on who goes first, so neither always runs on a fresher computer.
    if ((r % 2)); then run base "$r" "$BASE_JAR"; run head "$r" "$HEAD_JAR"
    else run head "$r" "$HEAD_JAR"; run base "$r" "$BASE_JAR"; fi
done

python3 "$ROOT/scripts/benchmark-compare.py" --threshold "$THRESHOLD" \
    --base-label "$BASE_LABEL" --head-label "$HEAD_LABEL" --report "$OUT/report.md" \
    --base "$OUT"/base-*.json --head "$OUT"/head-*.json
