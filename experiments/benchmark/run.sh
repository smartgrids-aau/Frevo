#!/bin/sh
# Runs the whole benchmark suite and writes a report for every experiment
# into results/benchmark/<name>/report.md. Takes about 25 minutes on 48 threads, an hour on four cores;
# can be interrupted and started again.
cd "$(dirname "$0")/../.."
for file in experiments/benchmark/*.frevo; do
	name=$(basename "$file" .frevo)
	echo "### $name"
	./frevo run "$file" --quiet --resume --out "results/benchmark/$name" | grep -v "^run "
	./frevo report "results/benchmark/$name" --retest 200 > /dev/null
done
