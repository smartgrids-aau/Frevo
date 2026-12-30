#!/bin/sh
# The strength between 0.6 and 1.5: GA (100 candidates) and CellularEA (100 cells), strengths 0.6 / 0.8 / 1 / 1.25 / 1.5, the
# seeds, problems and cost of the sweeps (run.sh, high.sh).
# usage: refine.sh       about 25 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
G="method.generations=100000"
for f in experiments/method-sweep/problems/*.frevo; do
	name=$(basename "$f" .frevo)
	out="results/method-sweep-refine/$name"
	./frevo run "$f" method=GA method.rateAdaptation=OFF method.mutationScale=1 "representation.mutationStrength=0.6|0.8|1|1.25|1.5" $G --jobs 4 --quiet --resume --out "$out/GA" > /dev/null &
	./frevo run "$f" method=CellularEA method.rateAdaptation=OFF method.mutationScale=1 "representation.mutationStrength=0.6|0.8|1|1.25|1.5" $G --jobs 4 --quiet --resume --out "$out/CellularEA" > /dev/null &
done
wait
for f in experiments/method-sweep/problems/*.frevo; do
	name=$(basename "$f" .frevo)
	for m in GA CellularEA; do ./frevo report "results/method-sweep-refine/$name/$m" --retest 200 > /dev/null; done
done
echo "### DONE $(date +%T)"
