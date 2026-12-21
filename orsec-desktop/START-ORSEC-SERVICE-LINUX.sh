#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"

mode=${1:-}
options=()
case "$mode" in
  '') ;;
  --presentation) options+=(-Dorsec.dataset=true) ;;
  *) printf '%s\n' 'Usage: ./START-ORSEC-SERVICE-LINUX.sh [--presentation]' >&2; exit 2 ;;
esac

if [[ ! -f build/classes/dz/orsec/core/OrsecServerMain.class ]]; then
  ./BUILD-MAVEN-LINUX.sh
fi
service_cp='build/classes:core/src/main/resources:lib/linux/*:lib/shared/*'
exec java "${options[@]}" -cp "$service_cp" dz.orsec.core.OrsecServerMain
