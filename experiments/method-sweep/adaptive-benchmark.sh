#!/bin/sh
# The benchmark experiments with the GA alone, the mutation rate adapting (rated by the mean) from a start at 1:
# to be compared with the benchmark of the day, which has a fixed rate of 0.3 for the GA, and the same with a rate of 1.
# usage: adaptive-benchmark.sh       about 10 minutes on 48 threads
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
for f in experiments/benchmark/*.frevo; do
	name=$(basename "$f" .frevo)
	echo "### $name"
	./frevo run "$f" method=GA method.rateScale=1 method.rateAdaptation=MEAN --quiet --resume --out "results/benchmark-adaptive/$name" > /dev/null
	./frevo run "$f" method=GA method.rateAdaptation=OFF method.rateScale=1 --quiet --resume --out "results/benchmark-rate1/$name" > /dev/null
	./frevo report "results/benchmark-adaptive/$name" --retest 200 > /dev/null
	./frevo report "results/benchmark-rate1/$name" --retest 200 > /dev/null
done
echo "### DONE"
