#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"

if (( $# > 1 )); then
  printf '%s\n' 'Usage: ./START-ORSEC-SERVICE-LINUX.sh [--demo|--presentation]' >&2
  exit 2
fi
mode=${1:-}
options=()
case "$mode" in
  '') ;;
  --demo) options+=(-Dorsec.demo=true) ;;
  --presentation) options+=(-Dorsec.dataset=true) ;;
  *) printf '%s\n' 'Usage: ./START-ORSEC-SERVICE-LINUX.sh [--demo|--presentation]' >&2; exit 2 ;;
esac

if [[ ! -f build/classes/dz/orsec/core/OrsecServerMain.class ]]; then
  ./BUILD-MAVEN-LINUX.sh
fi
service_cp='build/classes:core/src/main/resources:lib/linux/*:lib/shared/*'
exec java "${options[@]}" -cp "$service_cp" dz.orsec.core.OrsecServerMain
