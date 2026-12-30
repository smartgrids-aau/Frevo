#!/bin/sh
# D31: does the hall of fame in co-evolution help? Runs three settings of 'veterans' on predators and prey
# (30 runs each), then lets all final animals meet each other (CrossPlay.java).
# usage: run.sh             about 1 hour on 48 threads; can be interrupted and restarted
cd "$(dirname "$0")/../.." || exit 1
./build.sh || exit 1
./frevo run experiments/hall-of-fame/predator-prey.frevo --quiet --resume --out results/hall-of-fame/predator-prey | grep -v "^run "
java -cp target/classes experiments/hall-of-fame/CrossPlay.java results/hall-of-fame/predator-prey 6 | tee results/hall-of-fame/cross-play.md
