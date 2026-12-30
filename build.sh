#!/bin/sh
# Compiles FREVO into target/classes with plain javac (no Maven needed); safe for paths with spaces.
cd "$(dirname "$0")" || exit 1
mkdir -p target/classes
find src/main/java -name '*.java' > target/sources.txt
javac --release 17 -encoding UTF-8 -d target/classes @target/sources.txt &&
cp -r src/main/resources/. target/classes/
