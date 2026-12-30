#!/bin/sh
# The benchmark experiments that have the cellular algorithm, with CellularEA alone and its mutation rate adapting (rated by
# the mean): to be compared with docs/benchmark, where the rate is fixed.
# usage: cellular-benchmark.sh       about 10 minutes on 48 threads
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
for name in double-pole methods-light snn-light snn-swing-up snn-emergency-exit; do
	echo "### $name"
	./frevo run "experiments/benchmark/$name.frevo" method=CellularEA method.rateAdaptation=MEAN --quiet --resume --out "results/benchmark-cellular/$name" > /dev/null
	./frevo report "results/benchmark-cellular/$name" --retest 200 > /dev/null
done
echo "### DONE"
