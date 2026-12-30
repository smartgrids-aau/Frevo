#!/bin/sh
# NOTE: the options that lost in these measurements (strengthAdaptation, the ratings BEST and SURVIVORS) were removed
# afterwards (D57). To run this again use commit 34000aa; the reports are in docs/benchmark.
# The benchmark experiments with the GA alone, rate and strength both adapting (rated by the mean): to be compared with
# the benchmark (docs/benchmark, fixed rate and strength) and with adaptive-benchmark.sh (rate only).
# usage: both-benchmark.sh       about 20 minutes on 48 threads
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
for f in experiments/benchmark/*.frevo; do
	name=$(basename "$f" .frevo)
	echo "### $name"
	./frevo run "$f" method=GA method.rateAdaptation=MEAN method.strengthAdaptation=MEAN --quiet --resume --out "results/benchmark-both/$name" > /dev/null
	./frevo report "results/benchmark-both/$name" --retest 200 > /dev/null
done
echo "### DONE"
