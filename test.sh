#!/usr/bin/env bash
# Тесты игровой логики на обычной JVM (без Android).
set -euo pipefail
cd "$(dirname "$0")"
OUT=build/test-classes
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" src/io/github/vitalya2078/dronearena/Game.java \
  src/io/github/vitalya2078/dronearena/Enemies.java $(find tests -name '*.java')
for t in $(cd tests && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g'); do
  java -ea -Dstdout.encoding=UTF-8 -cp "$OUT" "$t"
done
