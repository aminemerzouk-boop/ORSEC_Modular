#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
mvn -q package
mvn -q -pl core dependency:copy-dependencies "-DoutputDirectory=$PWD/lib/linux"
mkdir -p build/classes
for module in core pc01 pc02 pc03 pc04 pc05 pc06 pc07; do
  cp -R "$module/target/classes/." build/classes/
done
printf '%s\n' 'Built desktop and prepared the existing Linux launchers.'
