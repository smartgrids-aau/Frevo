#!/bin/sh
# NOTE: the options that lost in these measurements (strengthAdaptation, the ratings BEST and SURVIVORS) were removed
# afterwards (D57). To run this again use commit 34000aa; the reports are in docs/benchmark.
# What else can adapt? The GA with its best settings (100 candidates, strength 1.0), seeds 101 to 120, six problems, 15 000
# evaluations: the rate with larger steps and other starts; the strength (steps, and starts of 0.3 and 2.0 against fixed
# values there); both together; self-adaptation of every candidate (tried and removed again: it did not beat the adaptation of groups; the runs are in docs/benchmark/adaptation-more); and the cellular algorithm. Rated by the mean.
# usage: adapt2.sh [problem ...]       about 40 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
names="$*"
[ -n "$names" ] || names=$(for f in experiments/method-sweep/problems/*.frevo; do basename "$f" .frevo; done)
M=MEAN
for name in $names; do
	echo "### $name $(date +%T)"
	file="experiments/method-sweep/problems/$name.frevo"
	out="results/adapt2/$name"
	v() { label=$1; shift; ./frevo run "$file" seed=101 runs=20 method.generations=100000 "$@" --jobs 2 --quiet --resume --out "$out/$label" > /dev/null & }
	v base method=GA method.rateAdaptation=OFF
	v rate-0.05 method=GA method.rateAdaptation=$M
	v rate-0.15 method=GA method.rateAdaptation=$M method.rateStep=0.15
	v rate-0.3 method=GA method.rateAdaptation=$M method.rateStep=0.3
	v rate-from-0.5 method=GA method.rateAdaptation=$M method.rateScale=0.5
	v rate-from-0.1 method=GA method.rateAdaptation=$M method.rateScale=0.1
	v strength-0.05 method=GA method.rateAdaptation=OFF method.strengthAdaptation=$M
	v strength-0.15 method=GA method.rateAdaptation=OFF method.strengthAdaptation=$M method.strengthStep=0.15
	v strength-from-0.3 method=GA method.rateAdaptation=OFF method.strengthAdaptation=$M method.mutationScale=0.5
	v fixed-strength-0.3 method=GA method.rateAdaptation=OFF method.mutationScale=0.5
	v strength-from-2 method=GA method.rateAdaptation=OFF method.strengthAdaptation=$M method.mutationScale=3.3333333
	v fixed-strength-2 method=GA method.rateAdaptation=OFF method.mutationScale=3.3333333
	v both method=GA method.rateAdaptation=$M method.strengthAdaptation=$M
	v cellular-base method=CellularEA method.rateAdaptation=OFF
	v cellular-rate method=CellularEA method.rateAdaptation=$M
	v cellular-strength method=CellularEA method.rateAdaptation=OFF method.strengthAdaptation=$M
	v cellular-both method=CellularEA method.rateAdaptation=$M method.strengthAdaptation=$M
	wait
	./frevo report "$out" --retest 200 > /dev/null
done
echo "### DONE $(date +%T)"
