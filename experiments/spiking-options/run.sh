#!/bin/sh
# NOTE: SpikingNet.adaptive, one of the two settings this study varies, was removed because of its result (STAGE6.md, D43).
# To run it again use the version of FREVO it was made with: commit d6b0331. The reports are in docs/benchmark/spiking-options.
# D29: do the two options of the spiking network help? Four variants (recurrent x adaptive) and the recurrent
# network as a reference, on seven problems, 20 runs and 300 generations each; reports with a retest.
# usage: run.sh [problem ...]       about 40 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
names="$*"
[ -n "$names" ] || names=$(for f in experiments/spiking-options/*.frevo; do basename "$f" .frevo; done)
for name in $names; do
	echo "### $name"
	file="experiments/spiking-options/$name.frevo"
	out="results/spiking-options/$name"
	./frevo run "$file" --quiet --resume --out "$out" | grep -v "^run "
	./frevo run "$file" representation=RecurrentNet SpikingNet.recurrent=false SpikingNet.adaptive=false \
		--quiet --resume --out "$out/RecurrentNet" | grep -v "^run "
	./frevo report "$out" --retest 200 > /dev/null
done
