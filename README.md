<div align="center">

# AtlasNotes

**Escribe a mano. Sin distracciones. Sin cuenta.**

Cuaderno para Android hecho para **tablets con stylus**: apuntes de clase, PDF anotados y pizarras
infinitas, todo en tu dispositivo.

<p>
  <img src="https://img.shields.io/badge/fase-2%20·%20Design-6f42c1?style=flat-square" alt="Fase 2 · Design" />
  <img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Compose-7f52ff?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin y Compose" />
  <img src="https://img.shields.io/badge/sin%20INTERNET-privada-555?style=flat-square" alt="Sin permiso INTERNET" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/licencia-MIT-orange?style=flat-square" alt="Licencia MIT" /></a>
</p>

<img src="docs/screenshots/editor.png" width="92%" alt="Editor Focus: nota escrita con pluma y subrayador" />
<br />
<em>El editor: barra de herramientas mínima y la página a pantalla completa</em>

[Qué tiene](#qué-tiene) · [Instalar](#instalar-y-compilar) · [Cómo se hace](#cómo-se-hace) ·
[Estado](#estado) · [Estructura](#estructura) · [Licencia](#créditos-y-licencia)

</div>

---

AtlasNotes es un fork de [XNotes](https://github.com/shardulvs/xnotes-android). Conserva su motor de
escritura (tinta con presión, baja latencia, lienzo infinito, PDF) y le pone encima una interfaz propia,
**Focus**, pensada para que al escribir no haya nada que distraiga.

| | |
|---|---|
| **Escritura** | Tinta con presión y baja latencia; el S Pen y la palma apoyada se tratan como debe ser |
| **Documentos** | Notas con páginas, lienzos infinitos y PDF anotables con exportación vectorial |
| **Privacidad** | Sin cuenta, anuncios ni telemetría; la app ni siquiera declara el permiso `INTERNET` |
| **Idiomas** | Español e inglés completos, con selector dentro de la app (Android 13+) |
| **Convivencia** | Se instala **al lado de XNotes** (`local.atlasnotes.app`) sin compartir datos |

## Qué tiene

### Escribir

- **Seis herramientas**: bolígrafo, pluma, lápiz, subrayador, borrador y lazo. Cada pluma recuerda su
  propio color.
- **Tres tamaños rápidos por pluma.** Una pulsación larga cambia el grosor que significa cada uno y se
  guarda.
- **Perfiles** para cada tipo de trabajo (Apuntes, Matemáticas, Ingeniería, Repaso, Concentración): un
  toque aplica plumas, colores y grosores; una pulsación larga guarda lo que tienes ahora.
- **S Pen**: el botón borra mientras se mantiene y devuelve la pluma al soltarlo. Apoyar la mano no deja
  trazos.

### Organizar

- **Biblioteca** con carpetas y subcarpetas, favoritos, recientes y papelera.
- **Color de carpeta** para distinguirlas de un vistazo, en la tarjeta y en el lateral.
- **Portadas de cuaderno**: 16 diseños (escolar, espiral, tapa dura, cosido, kraft, libro de cuentas…).
  La portada es solo la miniatura en la biblioteca; no ocupa una página de la nota.
- **Ancho de pantalla**: las notas nuevas se ajustan al ancho y el alto se adapta a la tablet en la que
  las abres.
- **Girar página**: cada página puede ser vertical u horizontal dentro del mismo cuaderno, desde el menú
  ⋯ del editor y con deshacer.
- **Índice** de la nota en un botón, no fijo a un lado.

<p align="center">
  <img src="docs/screenshots/library.png" width="48%" alt="Biblioteca con carpetas y notas con portada" />
  <img src="docs/screenshots/covers.png" width="48%" alt="Galería de portadas de cuaderno" />
</p>

## Instalar y compilar

No hay versión publicada: AtlasNotes se compila desde el código y se instala por `adb`.

**Requisitos**: JDK 21 para ejecutar Gradle (el código apunta a Java 17), Android SDK 36,
NDK 27.0.12077973 y CMake 3.22.1.

```bash
# Compilar el APK de depuración
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:assembleDebug

# Instalarlo en una tablet conectada
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

<details>
<summary><strong>Tests, lint y preflight</strong></summary>

```bash
# Tests y lint
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:testDebugUnitTest :app:lintDebug

# Antes de subir cambios: los mismos controles que la CI
# (alcance, traducciones, lint con baseline, tests y APK)
JAVA_HOME=/usr/lib/jvm/java-21-openjdk scripts/ci/preflight.sh
```

El lint heredado de XNotes tiene errores conocidos recogidos en `app/lint-baseline.xml`; el preflight
solo falla con incidencias nuevas. El JDK por defecto del sistema puede ser demasiado nuevo para
Gradle 8.13, de ahí el `JAVA_HOME` explícito.

</details>

## Cómo se hace

La regla es simple: **el motor no se toca**. La interfaz cambia; la escritura, el formato de archivo y
la persistencia siguen siendo los de XNotes.

```mermaid
flowchart LR
  subgraph propia["Capa propia · se cambia"]
    UI["Interfaz Focus<br/>biblioteca · editor · ajustes"]
  end
  subgraph motor["Motor de XNotes · protegido"]
    S["core/stroke · canvas · gl"]
    I["core/infinite"]
    F["format · persistencia"]
    N["JNI / C++"]
  end
  UI --> S & I & F
  S --> N
```

- **Zonas protegidas** (`core/stroke`, `canvas/`, `gl/`, `core/infinite`, `format/`, persistencia y
  JNI/C++): solo cambian con una propuesta aprobada antes.
- **Sin sorpresas**: nada de dependencias nuevas, telemetría ni permiso `INTERNET`.
- **Controlado**: cada cambio pasa un *preflight* local con los mismos controles que la CI.
- **Honesto**: las pruebas físicas se anotan tal cual; lo que no se ha probado queda como **PENDIENTE**.

## Estado

Estamos en la **fase 2 (Design, 0.2.0)**. Detalle en [`docs/STATUS.md`](docs/STATUS.md) y
[`docs/BACKLOG.md`](docs/BACKLOG.md).

| Fase | Versión | Qué | Estado |
|---|---|---|---|
| 1 | 0.1.0 Origin | Fork, identidad, ES/EN, iconos y barra de herramientas | ✅ Hecha, con CI en verde |
| 2 | 0.2.0 Design | Interfaz Focus: biblioteca, editor y ajustes | 🚧 Implementada; falta cerrar el gate |
| 3 | 0.3.0 Core | Mapa de dependencias, tests de caracterización, guardado seguro y recuperación | ⏭️ Siguiente |

**Probado en tablet** (Samsung SM-X400, con S Pen real): escritura con pluma, bolígrafo y lápiz, palma
apoyada, botón del lápiz, subrayador y lazo, deshacer y rehacer, guardar y reabrir, modo oscuro, español
e inglés, texto ampliado 1,5× y vertical.

**Pendiente de probar**: pantalla dividida, modo zurdo y TalkBack.

## Estructura

| Ruta | Contenido |
|---|---|
| `app/` | Módulo único de la app: Kotlin + Compose y motor nativo C++/JNI |
| `app/src/main/assets/templates/` | Plantillas de página y portadas (`.xtemplate`) |
| `docs/STATUS.md`, `docs/BACKLOG.md` | Tareas, gates y pendientes |
| `docs/design/` | Sistema de diseño de la interfaz Focus |
| `docs/phase-1/`, `docs/phase-2/`, `docs/phase-3/` | Mapa del código, baseline, inventario e informes |
| `docs/adr/` | Decisiones de arquitectura |
| `docs/TECHNICAL_DEBT.md` | Deuda técnica conocida |
| `scripts/ci/` | Preflight y controles de la CI |
| `tools/` | Validador de traducciones (`i18n/`) y utilidades de PDFium |
| `fastlane/`, `fdroid/` | Metadatos heredados de XNotes |

## Créditos y licencia

AtlasNotes se basa en [XNotes](https://github.com/shardulvs/xnotes-android) de Shardul Vikram Singh,
publicado bajo licencia MIT. Este fork mantiene la misma licencia: ver [`LICENSE`](LICENSE).

Los fallos de AtlasNotes no deben reportarse en el repositorio de XNotes.
