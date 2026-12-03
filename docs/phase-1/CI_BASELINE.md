# CI baseline (CI1-01)

Inventario del checkout sobre el que se monta la CI. Fecha: 2026-12-03. Base: `main` @ `efc7952` (XNotes `f2110141`, 0.9.13).

## Toolchain verificada

| Componente | Versión | Fuente |
|---|---|---|
| JDK para ejecutar Gradle | 21 (el 27 del sistema no sirve) | `ci/toolchain.env` |
| Java / Kotlin JVM target | 17 | `app/build.gradle.kts` |
| Gradle Wrapper | 8.13 | `gradle/wrapper/gradle-wrapper.properties` |
| AGP / Kotlin | 8.12.3 / 2.2.21 | `gradle/libs.versions.toml` |
| compileSdk / targetSdk / minSdk | 36 / 36 / 26 | `app/build.gradle.kts` |
| NDK / CMake | 27.0.12077973 / 3.22.1 | `app/build.gradle.kts` |
| ABI | arm64-v8a, armeabi-v7a, x86_64 | `abiFilters` |

## Proyecto

- Un módulo `:app`. Variantes `debug` (`local.atlasnotes.app.debug`, sufijo `-debug`) y `release` (R8; firma solo si hay configuración local).
- Tareas usadas: `:app:lintDebug`, `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:updateLintBaseline`.
- Salidas: `app/build/outputs/apk/debug/app-debug.apk`, `app/build/test-results/testDebugUnitTest/`, `app/build/reports/lint-results-debug.*`.
- Tests JVM: 232 ficheros, 2 768 tests (mínimo exigido en `ci/policy.json`). No hay tests instrumentados (`androidTest` no existe).
- Workflows heredados: ninguno (`.github/` no existía en el checkout).

## Lint

- Sin baseline, `lintDebug` falla con 377 errores heredados (TD-05).
- Desde el 2026-12-03 están congelados en `app/lint-baseline.xml` (377 errores, 227 avisos, 67 sugerencias), igual que la baseline medida en AN1-01: los cambios de AtlasNotes no añadieron errores. Cualquier error nuevo hace fallar el lint.
- No se regenera la baseline en cada ejecución; regenerarla requiere revisión del propietario (`app/lint-baseline.xml` está en la lista `review` del scope guard).

## Rutas protegidas

Verificadas contra `SOURCE_MAP.md`; definidas en `ci/policy.json`:

- **Bloqueo:** `cpp/` (PDFium, tree-sitter, JNI), `core/` (motor de trazo, modelo, infinito…), `canvas/`, `gl/`, `format/`, `jniLibs/`.
- **Revisión:** `platform/`, `settings/`, `EditorActivity.kt`, manifiesto, ficheros Gradle, Wrapper, `.github/`, `scripts/ci/`, `ci/`, `LICENSE`, baseline de lint.
- **No borrar:** `LICENSE`, `cpp/THIRD_PARTY`.
- **Permisos prohibidos:** `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`.

## Pendiente

- `actionlint` no está instalado; el YAML solo se ha validado con un parser genérico.
- `candidate.yml` (CI1-07), `security.yml` y tests instrumentados: no implementados.
- Protección de rama en GitHub con `quality-gate` obligatorio: la configura el propietario.
