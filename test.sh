#!/usr/bin/env bash
# Все быстрые тесты логики на обычной JVM (без Android).
exec "$(dirname "$0")/tests/run.sh" logic
