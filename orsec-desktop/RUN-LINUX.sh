#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"

if (( $# > 2 )); then
  printf '%s\n' 'Usage: ./RUN-LINUX.sh <module-slug> [--demo|--presentation]' >&2
  exit 2
fi
module=${1:-information-public}
mode=${2:-}
case "$module" in
  secours-evacuation) package=secoursetevacuation ;;
  securite-publique) package=securitepublique ;;
  sante-salubrite) package=santesalubrite ;;
  information-public) package=informationpublic ;;
  solidarite-ravitaillement) package=solidariteravitaillement ;;
  energie) package=energie ;;
  hebergement-provisoire) package=hebergementprovisoire ;;
  travaux-publics) package=travauxpublics ;;
  eau-potable) package=eaupotable ;;
  equipements-materiels) package=equipementsmateriels ;;
  liaison-telecommunications) package=liaisontelecommunications ;;
  transport) package=transport ;;
  expertise-bilan) package=expertisebilan ;;
  secretariat-general) package=secretariatgeneral ;;
  *)
    printf '%s\n' 'Usage: ./RUN-LINUX.sh <module-slug> [--demo|--presentation]' >&2
    exit 2
    ;;
esac

options=()
case "$mode" in
  '') ;;
  --demo) options+=(-Dorsec.demo=true) ;;
  --presentation) options+=(-Dorsec.dataset=true) ;;
  *) printf '%s\n' 'Mode must be --demo or --presentation.' >&2; exit 2 ;;
esac

launcher="build/classes/dz/orsec/modules/$package/Launcher.class"
if [[ ! -f "$launcher" || ! -f build/classes/dz/orsec/core/DesktopApp.class ]]; then
  ./BUILD-MAVEN-LINUX.sh
fi
app_cp='build/classes:core/src/main/resources:lib/linux/*:lib/shared/*'
exec java "${options[@]}" -cp "$app_cp" "dz.orsec.modules.$package.Launcher"
