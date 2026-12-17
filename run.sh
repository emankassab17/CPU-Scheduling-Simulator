#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
mkdir -p out
echo "Compiling..."
javac -encoding UTF-8 -d out *.java
echo "Starting Nucleus Scheduler on http://localhost:8080 ..."
java -cp out Main "$@"
