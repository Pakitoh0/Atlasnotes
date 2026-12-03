# AtlasNotes

Cuaderno para Android pensado para escribir a mano con stylus. Es un fork local de
[XNotes](https://github.com/shardulvs/xnotes-android) que conserva su motor de escritura y su
forma de trabajar, y le añade identidad propia, español nativo y una interfaz más clara en tablet.

<p>
  <img src="https://img.shields.io/badge/versión-0.0.1-blue?style=flat-square" alt="Versión 0.0.1" />
  <img src="https://img.shields.io/badge/fase-1%20·%20Origin%20%2F%20UI%20Refresh-6f42c1?style=flat-square" alt="Fase 1" />
  <img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/licencia-MIT-orange?style=flat-square" alt="Licencia MIT" /></a>
</p>

<p align="center">
  <img src="docs/screenshots/editor.png" width="90%" alt="Editor con un PDF anotado a mano en modo oscuro" />
  <br />
  <em>Editor heredado de XNotes: anotación de un PDF en modo oscuro</em>
</p>

## Qué es

- **Misma escritura que XNotes**: tinta con presión y baja latencia, lienzo infinito, PDF, exportación
  vectorial. El motor (`core/stroke`, `canvas/`, `gl/`, formato `.xnote`) no se toca.
- **Instalación independiente**: `applicationId` `local.atlasnotes.app`, convive con XNotes sin
  compartir datos.
- **Español e inglés**: traducción completa y selector de idioma dentro de la app (Android 13+).
- **Privada**: sin cuenta, sin anuncios, sin telemetría y sin permiso `INTERNET`.

## Estado

Versión objetivo **0.1.0** (fase 1). Detalle y gates en [`docs/STATUS.md`](docs/STATUS.md).

| ID | Tarea | Estado |
|---|---|---|
| AN1-01 | Auditoría, compilación y baseline | Hecho |
| AN1-02 | Fork, identidad e instalación independiente | Hecho |
| AN1-03 | ES/EN y selector de idioma | Hecho |
| AN1-04 | Iconos de bolígrafos y panel | Siguiente |
| AN1-05 | Barra de herramientas y editor | Pendiente |
| AN1-06 | Biblioteca, ajustes, tema y accesibilidad | Pendiente |
| AN1-07 | CI, validación física y APK 0.1.0 | Pendiente |

Las pruebas físicas con S Pen siguen pendientes.

## Compilar

Requisitos: JDK 21 para ejecutar Gradle (el código apunta a Java 17), Android SDK 36,
NDK 27.0.12077973 y CMake 3.22.1.

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:assembleDebug
```

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:testDebugUnitTest
```

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:lintDebug
```

El lint heredado de XNotes falla con errores conocidos; están documentados en
[`docs/phase-1/BASELINE.md`](docs/phase-1/BASELINE.md).

## Estructura

| Ruta | Contenido |
|---|---|
| `app/` | Módulo único de la app (Kotlin + Compose, motor nativo C++/JNI) |
| `plan.md` | Plan de la fase 1 |
| `docs/STATUS.md` | Tareas y gates |
| `docs/memory/` | `HANDOFF.md`, `MEMORY.md` y demás memoria entre sesiones |
| `docs/phase-1/` | Mapa del código, baseline, diseño e informe de pruebas |
| `docs/TECHNICAL_DEBT.md` | Deuda técnica conocida |
| `tools/` | Validador de traducciones (`i18n/`) y utilidades de PDFium |
| `fastlane/`, `fdroid/` | Metadatos heredados de XNotes |

## Créditos y licencia

AtlasNotes se basa en [XNotes](https://github.com/shardulvs/xnotes-android) de Shardul Vikram Singh,
publicado bajo licencia MIT. Este fork mantiene la misma licencia: ver [`LICENSE`](LICENSE).

Los fallos de AtlasNotes no deben reportarse en el repositorio de XNotes.
