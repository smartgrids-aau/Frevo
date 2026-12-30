#!/bin/sh
# Larger controllers: GA against separable CMA-ES on networks with 200 to 4 000 genes, and what the full
# covariance matrix costs. usage: run.sh        about 1 hour on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
for name in double-pole cell-pattern; do
	echo "### $name"
	./frevo run "experiments/large-controllers/$name.frevo" --quiet --resume --out "results/large-controllers/$name" | grep -v "^run "
	./frevo report "results/large-controllers/$name" --retest 50 > /dev/null
done
# What does one generation cost with the full covariance matrix and without? One run each, alone on the machine.
echo "### cost of a generation (seconds for 20 generations, one run, 1 thread)"
for hidden in 3 10 20 30; do
	for separable in false true; do
		start=$(date +%s)
		./frevo run problem=CartPole problem.poles=2 representation=RecurrentNet RecurrentNet.hidden=$hidden \
			method=CMAES method.separable=$separable method.population=50 method.generations=20 threads=1 --quiet \
			--out "results/large-controllers/cost/hidden=$hidden-separable=$separable" > /dev/null
		echo "hidden=$hidden separable=$separable: $(( $(date +%s) - start )) s"
	done
done
