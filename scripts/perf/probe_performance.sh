#!/usr/bin/env bash
# Solo con la aplicación de laboratorio ya instalada en un dispositivo autorizado.
set -euo pipefail
case "${1:-short}" in
    short) seconds=0 ;;
    dense) seconds=-1 ;;
    mixed) seconds=-2 ;;
    endurance) seconds=1800 ;;
    *) echo "Uso: $0 [short|dense|mixed|endurance]" >&2; exit 2 ;;
esac
out=$(mktemp)
trap 'rm -f "$out"' EXIT
adb shell am instrument -w -r -e performance "$seconds" \
    local.atlasnotes.app.lab.test/com.xnotes.formula.FormulaProbe | tee "$out"
grep -q '^INSTRUMENTATION_CODE: -1' "$out"
