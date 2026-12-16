#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
exec java -cp 'build/classes:build/orsec-sprint7.jar:core/src/main/resources:lib/linux/*:lib/shared/*:lib/windows/sqlite-jdbc-3.46.1.0.jar:lib/windows/slf4j-api-1.7.36.jar:lib/windows/slf4j-nop-1.7.36.jar' dz.orsec.core.PostgresStore "${1:-init}"
