#!/bin/sh
# Copies the reports made by run.sh into docs/benchmark/, where docs/BENCHMARK.md shows them.
# usage: publish.sh [results directory]     (default: results/benchmark)
cd "$(dirname "$0")/../.."
from=${1:-results/benchmark}
for dir in "$from"/*/; do
	name=$(basename "$dir")
	[ -f "$dir/report.md" ] || continue
	mkdir -p "docs/benchmark/$name"
	cp "$dir/report.md" "$dir/convergence.svg" "$dir/finals.svg" "docs/benchmark/$name/"
	echo "docs/benchmark/$name"
done
