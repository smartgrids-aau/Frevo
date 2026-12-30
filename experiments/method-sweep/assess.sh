#!/bin/sh
# How good is each method, as it comes and tuned? Every method with its default settings and with the best setting
# of the sweep (best mean rank over the six problems), on new seeds (101 to 120, the sweep used 1 to 15), the same
# 15 000 evaluations for all, 20 runs, plus random search and two runs with the growing network.
# usage: assess.sh [problem ...]       about 30 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
names="$*"
[ -n "$names" ] || names=$(for f in experiments/method-sweep/problems/*.frevo; do basename "$f" .frevo; done)
G="method.generations=100000"
for name in $names; do
	echo "### $name $(date +%T)"
	file="experiments/method-sweep/problems/$name.frevo"
	out="results/method-assessment/$name"
	run() { label=$1; shift; ./frevo run "$file" seed=101 runs=20 "$@" $G --jobs 6 --quiet --resume --out "$out/$label" > /dev/null; }
	run RandomSearch method=RandomSearch &
	run GA-default method=GA method.rateAdaptation=OFF method.rateScale=1 method.population=50 method.mutationScale=1 &
	run GA-tuned method=GA method.rateAdaptation=OFF method.rateScale=1 method.population=100 method.mutationScale=1.67 &
	run CellularEA-default method=CellularEA method.rateAdaptation=OFF method.rateScale=1 method.width=10 method.mutationScale=1 &
	run CellularEA-tuned method=CellularEA method.rateAdaptation=OFF method.rateScale=1 method.width=20 method.mutationScale=1.67 &
	run NEAT-default method=NEAT method.rateScale=1 method.population=150 method.mutationScale=1 &
	run NEAT-tuned method=NEAT method.rateScale=1 method.population=50 method.mutationScale=1 &
	run CMAES-default method=CMAES method.population=0 method.stepSize=0.5 &
	run CMAES-tuned method=CMAES method.population=50 method.stepSize=1 &
	run GA+NeatNet method=GA method.rateAdaptation=OFF method.rateScale=1 representation=NeatNet NeatNet.recurrent=true &
	run NEAT+NeatNet method=NEAT method.rateScale=1 representation=NeatNet NeatNet.recurrent=true &
	wait
	./frevo report "$out" --retest 200 > /dev/null
done
echo "### DONE $(date +%T)"
