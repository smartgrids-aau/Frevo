#!/bin/sh
# How long does an exported controller take per decision on an Arduino Uno, and how much memory does it need?
# Evolves one controller per representation, exports it with floating-point and with fixed-point arithmetic,
# compiles both for the ATmega328P and counts processor cycles in the simulator simavr.
# Needs avr-g++, avr-libc and simavr (Debian/Ubuntu: gcc-avr avr-libc simavr).
# usage: run.sh [directory for the results]      (default: results/avr-speed)
cd "$(dirname "$0")/../.."
root=$(pwd)
out=${1:-results/avr-speed}
mkdir -p "$out"
out=$(cd "$out" && pwd)
report="$out/report.md"
{
	echo "| controller | arithmetic | cycles per decision | ms at 16 MHz | flash, bytes | RAM, bytes |"
	echo "|---|---|---|---|---|---|"
} > "$report"
for spec in "FeedForwardNet" "RecurrentNet" "SpikingNet" "MealyMachine" "NeatNet"; do
	dir="$out/$spec"
	./frevo run problem=CartPole representation="$spec" method.generations=20 name="$spec" --quiet --out "$dir" > /dev/null 2>&1
	for language in arduino arduino-fixed; do
		./frevo export "$dir/run-000.json" "$language" --out "$dir/$language.ino" > /dev/null 2>&1 || continue
		{ cat "$dir/$language.ino"; cat experiments/avr-speed/measure.cpp; } > "$dir/$language.cpp"
		fixed=""
		[ "$language" = arduino-fixed ] && fixed=-DFIXED
		avr-g++ -mmcu=atmega328p -DF_CPU=16000000UL -Os -Wall $fixed -I "$root/src/test/resources/avr-stub" \
			-o "$dir/$language.elf" "$dir/$language.cpp" -lm || exit 1
		cycles=$(timeout 120 simavr -m atmega328p -f 16000000 "$dir/$language.elf" 2>&1 | grep -o 'cycles [0-9]*' | cut -d' ' -f2)
		set -- $(avr-size "$dir/$language.elf" | tail -1)
		echo "| $spec | $([ -n "$fixed" ] && echo fixed || echo float) | $cycles | $(awk "BEGIN { printf \"%.2f\", $cycles / 16000 }") | $(($1 + $2)) | $(($2 + $3)) |" >> "$report"
	done
done
cat "$report"
