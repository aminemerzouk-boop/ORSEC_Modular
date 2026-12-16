#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
post=${1:-PC07}
post=${post,,}
if [[ ! "$post" =~ ^pc0[1-7]$ ]]; then
  printf '%s\n' 'Usage: ./RUN-LINUX.sh [PC01..PC07] [--demo|--presentation]' >&2
  exit 2
fi
options=()
if [[ "${2:-}" == "--demo" ]]; then
  options+=("-Dorsec.demo=true")
fi
if [[ "${2:-}" == "--presentation" ]]; then
  options+=("-Dorsec.dataset=true")
fi
app_cp='build/classes:build/orsec-sprint7.jar:core/src/main/resources:lib/linux/*:lib/shared/*:lib/windows/sqlite-jdbc-3.46.1.0.jar:lib/windows/slf4j-api-1.7.36.jar:lib/windows/slf4j-nop-1.7.36.jar'
if [[ ! -f build/orsec-sprint7.jar && ! -f build/classes/dz/orsec/core/DesktopApp.class ]]; then
  mkdir -p build/classes
  find core/src/main/java core/src/main/features pc0[1-7]/src/main/java -name '*.java' > build/sources.txt
  javac -encoding UTF-8 --release 17 -cp "$app_cp" -d build/classes @build/sources.txt
fi
exec java "${options[@]}" -cp "$app_cp" "dz.orsec.$post.Launcher"
