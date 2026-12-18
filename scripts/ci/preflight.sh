#!/usr/bin/env bash
# Preflight local de AtlasNotes: los mismos controles que .github/workflows/ci.yml, en este orden.
# Uso: scripts/ci/preflight.sh [BASE]   (BASE por defecto: origin/main)
# JAVA_HOME debe apuntar a un JDK compatible con Gradle 8.13 (21), no al JDK por defecto del sistema.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
BASE="${1:-origin/main}"
OUT="build/ci-report"
MIN_TESTS="$(python3 -c 'import json; print(json.load(open("ci/policy.json"))["min_unit_tests"])')"

echo "== Pruebas de los controles"
python3 -m unittest discover -s scripts/ci/tests

echo "== Scope guard ($BASE hasta el árbol de trabajo, incluidos archivos nuevos)"
python3 scripts/ci/check-scope.py --base "$BASE" --worktree --notify

echo "== Recursos ES/EN"
python3 tools/i18n/check_translation.py app/src/main/res/values/strings.xml app/src/main/res/values-es/strings.xml

echo "== Gradle: lint, tests JVM, APK debug y APK release sin firmar"
./gradlew --no-daemon :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease

echo "== Informes"
# Si el APK está al día Gradle lo reutiliza (UP-TO-DATE); su comprobación de entradas es la que vale.
python3 scripts/ci/check-reports.py --junit app/build/test-results/testDebugUnitTest --min-tests "$MIN_TESTS" \
  --apk app/build/outputs/apk/debug/app-debug.apk --out "$OUT" --sha "$(git rev-parse HEAD)"
echo "== APK release: permisos, R8 y licencias"
BT="$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/* | sort -V | tail -1)"
python3 scripts/ci/check-release.py --apk app/build/outputs/apk/release/app-release-unsigned.apk \
  --mapping app/build/outputs/mapping/release/mapping.txt --aapt2 "$BT/aapt2" --out "$OUT/release" --sha "$(git rev-parse HEAD)"
echo "preflight: PASS (evidencia en $OUT)"
