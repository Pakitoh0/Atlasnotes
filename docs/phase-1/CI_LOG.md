# CI log

Incidencias, ejecuciones, excepciones y resultados de la CI. Lo más reciente arriba.

## 2026-12-03 · CI1-01 a CI1-03 y CI1-06 (local)

- **Commit base:** `efc7952` + cambios de AN1-04 y CI sin commitear en el momento de la prueba.
- **Preflight local** (`scripts/ci/preflight.sh`, JDK 21): PASS.
  - Pruebas de los controles: 14/14 (scope guard: drawable PASS; CMake, serializador, borrado de LICENSE, renombre de archivo protegido e `INTERNET` FAIL; cambio del guard → revisión; base inexistente → error. Informes: sin JUnit, cero tests, test fallido, menos del mínimo y APK antiguo → FAIL).
  - Scope guard contra `origin/main`: PASS (evalúa solo lo commiteado).
  - ES/EN: sin problemas.
  - Lint: sin errores nuevos (377 errores, 227 avisos y 67 sugerencias filtrados por `app/lint-baseline.xml`).
  - Tests JVM: 2 768, 0 fallos, 0 errores, 0 omitidos.
  - APK debug: 62,4 MB, generado.
- **Incidencia corregida:** la primera versión rechazaba el APK si era anterior al inicio de la ejecución. Gradle lo reutiliza (`UP-TO-DATE`) cuando el cambio no afecta al APK (p. ej. el bloque `lint {}`), así que daba un falso FAIL. Ahora `--since` es opcional: en CI el checkout es limpio y sin caché de build, y en local manda la comprobación de entradas de Gradle.
- **GitHub Actions:** `ci.yml` se activa con el push de este commit; primer run PENDIENTE de revisar.
- **Pendiente:** `actionlint` (no instalado), `candidate.yml`, protección de rama con `quality-gate`.

## 2026-12-03 · Primer run en GitHub (47103517668): FAIL

- `scope` y `resources`: PASS. `android`: FAIL en el paso «Toolchain»: `$GITHUB_ENV` no admite comentarios y `ci/toolchain.env` empieza con `#`. `quality-gate`: FAIL (correcto, `android` no pasó).
- Corrección: cargar solo las líneas `CLAVE=valor` (`grep -E '^[A-Z_]+='`). Sin commitear todavía.
