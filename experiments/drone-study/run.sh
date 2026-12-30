#!/bin/sh
# The drone experiment of 2012 on this version of FREVO: evolved teams against simple algorithms (docs/DRONES.md).
# usage: run.sh       about 15 minutes on 4 cores; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
for name in references evolved; do
	./frevo run "experiments/drone-study/$name.frevo" --quiet --resume --out "results/drone-study/$name" | grep -v "^run "
done
./frevo report results/drone-study/evolved --retest 200 > /dev/null
