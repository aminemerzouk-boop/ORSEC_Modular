#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"

mvn -q package
mvn -q -pl core dependency:copy-dependencies "-DoutputDirectory=$PWD/lib/linux"

rm -rf build/classes
mkdir -p build/classes
for module in \
  core \
  module-secours-evacuation module-securite-publique module-sante-salubrite \
  module-information-public module-solidarite-ravitaillement module-energie \
  module-hebergement-provisoire module-travaux-publics module-eau-potable \
  module-equipements-materiels module-liaison-telecommunications module-transport \
  module-expertise-bilan module-secretariat-general; do
  cp -a "$module/target/classes/." build/classes/
done
cp -a core/src/main/resources/. build/classes/
printf '%s\n' 'Built the shared ORSEC service and all 14 standalone module launchers.'
