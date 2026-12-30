#!/bin/sh
# Is the simplified GA as good as the old one in long runs? Runs every experiment of this directory
# (1000 generations, 20 runs, two GAs) and reports with a retest of the champions on 200 unseen conditions.
# usage: run.sh [experiment name ...]       (default: all)       about 40 minutes on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
mkdir -p target/study && javac -cp target/classes -d target/study experiments/ga-study/study/*.java || exit 1
export FREVO_CLASSPATH="$PWD/target/study"
names="$*"
[ -n "$names" ] || names=$(for f in experiments/ga-study/*.frevo; do basename "$f" .frevo; done)
for name in $names; do
	echo "### $name"
	./frevo run "experiments/ga-study/$name.frevo" --quiet --resume --out "results/ga-study/$name" | grep -v "^run "
	./frevo report "results/ga-study/$name" --retest 200 > /dev/null
done
