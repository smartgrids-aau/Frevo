#!/bin/sh
# D32 revisited: problems that were meant to need novelty search (a maze with a trap) and plastic networks
# (a bandit whose rule changes), with the methods and networks FREVO has. The problems and novelty search are
# in study/, outside the catalogue. usage: run.sh       about 5 minutes on 48 threads
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
mkdir -p target/study-open && javac -cp target/classes -d target/study-open experiments/open-problems/study/*.java || exit 1
export FREVO_CLASSPATH="$PWD/target/study-open"
for name in maze bandit; do
	echo "### $name"
	./frevo run "experiments/open-problems/$name.frevo" --quiet --resume --out "results/open-problems/$name" | grep -v "^run "
	./frevo report "results/open-problems/$name" --retest 200 > /dev/null
done
