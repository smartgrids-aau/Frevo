#!/bin/sh
# Does the best mutation go beyond strength 1.0? GA and CellularEA, strength 1 / 1.5 / 2 / 3 (a step of up to three
# times the range of a weight) x population (GA 50 / 100 / 200; CellularEA grid width 10 / 20 / 40), the same
# 15 000 evaluations for every variant, the seeds and problems of the sweep (run.sh).
# usage: high.sh       about 40 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
G="method.generations=100000 method.rateScale=1"
for f in experiments/method-sweep/problems/*.frevo; do
	name=$(basename "$f" .frevo)
	out="results/method-sweep-high/$name"
	./frevo run "$f" method=GA method.rateAdaptation=OFF method.mutationScale=1 "representation.mutationStrength=1|1.5|2|3" "method.population=50|100|200" $G --jobs 4 --quiet --resume --out "$out/GA" > /dev/null &
	./frevo run "$f" method=CellularEA method.rateAdaptation=OFF method.mutationScale=1 "representation.mutationStrength=1|1.5|2|3" "method.width=10|20|40" $G --jobs 4 --quiet --resume --out "$out/CellularEA" > /dev/null &
done
wait
for f in experiments/method-sweep/problems/*.frevo; do
	name=$(basename "$f" .frevo)
	for m in GA CellularEA; do ./frevo report "results/method-sweep-high/$name/$m" --retest 200 > /dev/null; done
done
echo "### DONE $(date +%T)"
