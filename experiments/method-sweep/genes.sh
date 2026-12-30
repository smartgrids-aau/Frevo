#!/bin/sh
# NOTE: mutationGenes (the setting this experiment varies) was removed from the representations after this measurement, because it
# did not beat the share of genes (STAGE6.md, section 14); the reports are in docs/benchmark/mutation-genes.
# A rate relative to the number of genes: the experiments of the benchmark with the GA alone, a fixed number of changed genes
# per mutation (3, 10, 30) instead of a share, for every network. To be compared with the benchmark (docs/benchmark, rate 1).
# usage: genes.sh [3 10 30]       about 1 hour on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
ks="$*"
[ -n "$ks" ] || ks="3 10 30"
for k in $ks; do
	for f in experiments/benchmark/*.frevo; do
		name=$(basename "$f" .frevo)
		echo "### k=$k $name $(date +%T)"
		./frevo run "$f" method=GA method.rateAdaptation=OFF "RecurrentNet.mutationGenes=$k" "FeedForwardNet.mutationGenes=$k" "SpikingNet.mutationGenes=$k" "NeatNet.mutationGenes=$k" \
			--quiet --resume --out "results/genes/k$k/$name" > /dev/null
		./frevo report "results/genes/k$k/$name" --retest 200 > /dev/null
	done
done
echo "### DONE $(date +%T)"
