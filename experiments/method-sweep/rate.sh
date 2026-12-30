#!/bin/sh
# The fixed mutation rate beat the adaptation of adaptive.sh. Is a rate of 0.3 better than 1 for the other methods too?
# CellularEA (its default settings) and NEAT (scale 1, 150 candidates), rate 0.3 / 0.6 / 1, seeds 101 to 120, six problems.
# usage: rate.sh       about 20 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
G="method.generations=100000 method.rateScale=1"
for f in experiments/method-sweep/problems/*.frevo; do
	name=$(basename "$f" .frevo)
	out="results/rate-check/$name"
	./frevo run "$f" seed=101 runs=20 method=CellularEA method.rateAdaptation=OFF "representation.mutationRate=0.3|0.6|1" $G --jobs 4 --quiet --resume --out "$out/CellularEA" > /dev/null &
	./frevo run "$f" seed=101 runs=20 method=NEAT method.mutationScale=1 "representation.mutationRate=0.3|0.6|1" $G --jobs 4 --quiet --resume --out "$out/NEAT" > /dev/null &
done
wait
for f in experiments/method-sweep/problems/*.frevo; do
	name=$(basename "$f" .frevo)
	for m in CellularEA NEAT; do ./frevo report "results/rate-check/$name/$m" --retest 200 > /dev/null; done
done
echo "### DONE $(date +%T)"
