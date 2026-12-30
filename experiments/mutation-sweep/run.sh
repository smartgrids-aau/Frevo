#!/bin/sh
# D28: sweep of the mutation settings of the GA (strength of a mutation x share of the genes that change)
# on six problems, 20 runs and 300 generations each; reports with a retest of the final champions.
# usage: run.sh [problem ...]       about 30 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
names="$*"
[ -n "$names" ] || names=$(for f in experiments/mutation-sweep/*.frevo; do basename "$f" .frevo; done)
for name in $names; do
	echo "### $name"
	./frevo run "experiments/mutation-sweep/$name.frevo" --quiet --resume --out "results/mutation-sweep/$name" | grep -v "^run "
	./frevo report "results/mutation-sweep/$name" --retest 200 > /dev/null
done
