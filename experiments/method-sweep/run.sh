#!/bin/sh
# Sweet spot of every method: size of a mutation (a multiplier on the representation's strength 0.6, so 0.25 / 0.5 /
# 1 / 1.67 are strengths 0.15 / 0.3 / 0.6 / 1.0) x population size for GA, CellularEA and NEAT; population x
# initial step size for CMAES; the same number of evaluations (15 000) for every variant, 15 runs, six problems.
# Then predators and prey with Coevolution. usage: run.sh [problem ...]
# about 2 hours on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
names="$*"
[ -n "$names" ] || names=$(for f in experiments/method-sweep/problems/*.frevo; do basename "$f" .frevo; done)
scale="0.25|0.5|1|1.67"
for name in $names; do
	echo "### $name $(date +%T)"
	file="experiments/method-sweep/problems/$name.frevo"
	out="results/method-sweep/$name"
	./frevo run "$file" method=GA method.rateAdaptation=OFF "method.mutationScale=$scale" "method.population=20|50|100" method.generations=100000 method.rateScale=1 --jobs 12 --quiet --resume --out "$out/GA" > /dev/null &
	./frevo run "$file" method=CellularEA method.rateAdaptation=OFF "method.mutationScale=$scale" "method.width=4|10|20" method.generations=100000 method.rateScale=1 --jobs 12 --quiet --resume --out "$out/CellularEA" > /dev/null &
	./frevo run "$file" method=NEAT "method.mutationScale=$scale" "method.population=50|100|200" method.generations=100000 method.rateScale=1 --jobs 12 --quiet --resume --out "$out/NEAT" > /dev/null &
	./frevo run "$file" method=CMAES "method.population=25|50|100" "method.stepSize=0.25|0.5|1" method.generations=100000 --jobs 12 --quiet --resume --out "$out/CMAES" > /dev/null &
	wait
	for m in GA CellularEA NEAT CMAES; do ./frevo report "$out/$m" --retest 200 > /dev/null; done
done
echo "### coevolution $(date +%T)"
./frevo run experiments/method-sweep/coevolution.frevo --quiet --resume --out results/method-sweep/coevolution | grep -v "^run "
java -cp target/classes experiments/hall-of-fame/CrossPlay.java results/method-sweep/coevolution 4 | tee results/method-sweep/coevolution/cross-play.md
echo "### DONE $(date +%T)"
