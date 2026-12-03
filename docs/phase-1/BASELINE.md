# Baseline de XNotes (AN1-01)

> Medido el 2026-12-03 sobre XNotes **sin cambios**. Lo no medido figura como `PENDIENTE`. Variante: **debug** (no comparar con release).

## Checkout

| Dato | Valor |
|---|---|
| Commit | `f211014185604260dd89738a22be62b6f7b663be` ("Bump to 0.9.13") = `upstream/master` = `origin/master` |
| Rama | `master` |
| Remotes | `origin` = repo GitHub del propietario (AtlasNotes); `upstream` = shardulvs/xnotes-android |
| Commit probado antes en la tablet | **DESCONOCIDO**. En la tablet no hay XNotes en el usuario 0; el usuario 150 (probable Carpeta segura) no es accesible por ADB |

## Entorno de compilación (Omarchy)

| Componente | Valor |
|---|---|
| JDK | OpenJDK 21.0.13 (`/usr/lib/jvm/java-21-openjdk`). El JDK 27 por defecto no sirve con Gradle 8.13 |
| Gradle | 8.13 (wrapper) |
| SDK | platform `android-36`, build-tools `36.0.0` (instalados 2026-12-03 con `sdkmanager`) |
| NDK / CMake | `27.0.12077973` / `3.22.1` (instalados 2026-12-03) |
| `local.properties` | no existe; basta `ANDROID_HOME` exportado |

## Compilación y calidad

| Tarea | Resultado |
|---|---|
| `./gradlew --version`, `projects`, `:app:tasks --all` | OK. Un único proyecto `:app` |
| `:app:assembleDebug` (en limpio) | **BUILD SUCCESSFUL**, 6 min 55 s, 44 tareas. 24 líneas de warning (C/C++ de terceros y Kotlin) |
| `:app:testDebugUnitTest` | **2 768 tests, 0 fallos, 0 errores, 0 omitidos** (227 clases) |
| `:app:lintDebug` | **FALLA con errores heredados** (3 min 22 s). Ver sección Lint |
| Tests instrumentados | no existen |

### Lint heredado (XNotes sin cambios)

377 errores, 227 warnings, 67 hints (`app/build/reports/lint-results-debug.{html,xml}`). Errores:

| Regla | Nº | Nota |
|---|---:|---|
| `MissingTranslation` | 304 | La traducción zh-Hans está incompleta (815 de 1 115). **El español debe entrar completo** para no sumar errores |
| `LocalContextGetResourceValueCall` | 56 | Patrón Compose de upstream |
| `NewApi` | 8 | Llamadas por encima de minSdk 26 sin comprobación |
| `WrongConstant`, `RestrictedApi`, `ByteOrderMark` | 3 + 3 + 3 | — |

Lint no tiene `lint-baseline.xml`. Para que "sin errores nuevos" se pueda comprobar automáticamente hace falta crearlo (AN1-07); no se ha tocado la configuración de build.

## APK de referencia

| Dato | Valor |
|---|---|
| Fichero | `app/build/outputs/apk/debug/app-debug.apk` |
| Paquete / versión | `com.xnotes.debug` / `0.9.13-debug` (versionCode 74) |
| Tamaño | 62 373 755 bytes (59,5 MiB), 3 ABIs |
| SHA-256 | `12a02f55fd8e251757ea3ba8377f6fd42cbb24ffd85fa4943eae38a39ee05fc4` |
| Nativo arm64-v8a | `libxnotests.so` 15,3 MB, `libxnotespdf.so` 5,0 MB |

## Dispositivo

| Dato | Valor |
|---|---|
| Modelo | SM-X400 (Galaxy Tab S10 Lite Wi‑Fi) |
| Android / One UI / SDK | 16 / 8.5 / 36, build `BP4A.251205.006.X400XXS8CZI2` |
| Pantalla | 2112×1320 en horizontal, 240 dpi, modos de 60 y 90 Hz; activo en la medición: 90 Hz |
| Condiciones | batería 44 %, 23,4 °C, conectada por USB (cargando), sesión ADB |

## Rendimiento (debug, una sesión)

| Métrica | Método | Resultado |
|---|---|---|
| Arranque en frío | `am start -S -W`, 5 repeticiones | 1 802 / 1 803 / 1 890 / 1 921 / 1 989 ms; **mediana 1 890 ms** |
| PSS en reposo (pantalla inicial) | `dumpsys meminfo`, 3 muestras | **~174 MB** (174 165–174 311 KB) |
| PSS en el editor (lienzo infinito vacío, tras paneo) | 3 muestras | **~246 MB** (245 749–247 873 KB; pico 253 328 KB justo tras el paneo) |
| Fluidez del paneo en el lienzo infinito | `dumpsys SurfaceFlinger --latency` en el SurfaceView GL; 12 arrastres de dedo de 800 ms | 126 intervalos: media 11,17 ms, p99 11,21 ms, **0 fotogramas por encima de 1,5 vsync** (90 Hz sostenidos) |

Limitaciones:
- `dumpsys gfxinfo` da 0 fotogramas: el lienzo pinta con GLES en un `SurfaceView`, fuera de HWUI. Para el lienzo hay que usar SurfaceFlinger.
- El búfer de `--latency` guarda solo los últimos ~128 fotogramas: es una muestra corta.
- Una sola sesión, sin repetir en frío ni con la batería sin cargar. Sirve como referencia, no como benchmark.
- El lienzo de prueba está vacío. Con «dibujar con el dedo» desactivado por defecto, los toques ADB hacen paneo, no trazos.

## Fixture

`baseline_fixture` (lienzo infinito vacío) en «App storage» de `com.xnotes.debug`. Sin apuntes personales.

## Pruebas físicas — PENDIENTE (requieren S Pen)

Escritura rápida y lenta, presión, botón lateral, apoyo de la palma, cambio de herramienta, borrador y lazo, PDF, guardar/cerrar/reabrir con contenido, latencia del S Pen (subjetiva). El propietario valoró XNotes positivamente; esa valoración no se registra como medición.

## Captura de referencia

`before-canvas-toolbar.png`: barra del lienzo infinito original. Los cinco primeros bolígrafos se distinguen apenas por una «V» de distinto grosor.
