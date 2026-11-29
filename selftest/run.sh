#!/bin/sh
# Compiles the pure-Java core and runs the self test against the real tab dumps in selftest/fixtures.
# usage: sh selftest/run.sh [-v]     (-v prints a text preview of every area)
set -e
cd "$(dirname "$0")/.."
rm -rf build/selftest && mkdir -p build/selftest
javac -d build/selftest src/main/java/dev/skytab/core/*.java selftest/SelfTest.java
java -cp build/selftest SelfTest selftest/fixtures $1
