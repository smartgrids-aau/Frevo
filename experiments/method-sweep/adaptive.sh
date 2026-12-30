#!/bin/sh
# NOTE: the options that lost in these measurements (strengthAdaptation, the ratings BEST and SURVIVORS) were removed
# afterwards (D57). To run this again use commit 34000aa; the reports are in docs/benchmark.
# Can the GA find its own mutation rate? Fixed rate against the adaptation, rated by the best offspring of a group (BEST),
# by the mean of a group (MEAN) or by the number of offspring that became parents (SURVIVORS); GA at its best settings
# (100 candidates, strength 1.0), the same 15 000 evaluations, seeds 101 to 120, six problems.
# and, as controls, fixed rates of 0.3 and 0.6; then the same adaptations started at the best rate, 0.3.
# usage: adaptive.sh [problem ...]       about 15 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
names="$*"
[ -n "$names" ] || names=$(for f in experiments/method-sweep/problems/*.frevo; do basename "$f" .frevo; done)
for name in $names; do
	echo "### $name $(date +%T)"
	./frevo run "experiments/method-sweep/problems/$name.frevo" seed=101 runs=20 method=GA "method.rateAdaptation=OFF|BEST|MEAN|SURVIVORS" \
		method.generations=100000 method.rateScale=1 --quiet --resume --out "results/rate-adaptation/$name" > /dev/null
	# the controls: no adaptation, but a lower rate all the way
	./frevo run "experiments/method-sweep/problems/$name.frevo" seed=101 runs=20 method=GA method.rateAdaptation=OFF "representation.mutationRate=0.3|0.6" 		method.generations=100000 method.rateScale=1 --quiet --resume --out "results/rate-adaptation/$name" > /dev/null
	./frevo report "results/rate-adaptation/$name" --retest 200 > /dev/null
	# the same, started at the rate that was best (0.3, the default of the GA now)
	./frevo run "experiments/method-sweep/problems/$name.frevo" seed=101 runs=20 method=GA method.rateScale=0.3 "method.rateAdaptation=OFF|BEST|MEAN|SURVIVORS" 		method.generations=100000 --quiet --resume --out "results/rate-adaptation-from-0.3/$name" > /dev/null
	./frevo report "results/rate-adaptation-from-0.3/$name" --retest 200 > /dev/null
done
echo "### DONE $(date +%T)"
