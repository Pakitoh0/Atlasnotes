<div align="center">

# AtlasNotes

**Escribe a mano. Sin distracciones. Sin cuenta.**

Cuaderno para Android hecho para **tablets con stylus**, con una interfaz que se aparta para dejarte
escribir.

<p>
  <img src="https://img.shields.io/badge/fase-2%20·%20Design-6f42c1?style=flat-square" alt="Fase 2 · Design" />
  <img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Compose-7f52ff?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin y Compose" />
  <img src="https://img.shields.io/badge/sin%20INTERNET-privada-555?style=flat-square" alt="Sin permiso INTERNET" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/licencia-MIT-orange?style=flat-square" alt="Licencia MIT" /></a>
</p>

<img src="docs/screenshots/guia-editor.png" width="92%" alt="Editor Focus: nota escrita con pluma y subrayador" />
<br />
<em>El editor: barra de herramientas mínima y la página a pantalla completa</em>

[Qué aporta](#qué-aporta) · [Guía con capturas](docs/GUIA.md) · [Compilar](#compilar) · [Cómo se hace](#cómo-se-hace) ·
[Estado](#estado) · [Licencia](#licencia)

</div>

---

## Qué aporta

### Interfaz Focus

Biblioteca, editor y ajustes rediseñados para que al escribir no haya nada que distraiga: cabecera
mínima, barra de herramientas con etiquetas y la página a pantalla completa.

<p align="center">
  <img src="docs/screenshots/guia-biblioteca.png" width="48%" alt="Biblioteca con carpetas y notas con portada" />
  <img src="docs/screenshots/guia-portadas.png" width="48%" alt="Galería de portadas de cuaderno" />
</p>

<p align="center">
  <img src="docs/screenshots/guia-biblioteca-oscuro.png" width="48%" alt="Biblioteca en tema oscuro" />
  <img src="docs/screenshots/guia-editor-oscuro.png" width="48%" alt="Editor en tema oscuro" />
</p>

### Escribir

- **Un color por pluma**: cada pluma recuerda el suyo.
- **Tres tamaños rápidos por pluma.** Una pulsación larga cambia el grosor que significa cada uno y se
  guarda.
- **Perfiles** para cada tipo de trabajo (Apuntes, Matemáticas, Ingeniería, Repaso, Concentración): un
  toque aplica plumas, colores y grosores; una pulsación larga guarda lo que tienes ahora.
- **Girar página**: cada página puede ser vertical u horizontal dentro del mismo cuaderno, desde el
  menú ⋯ del editor y con deshacer.
- **Índice** de la nota en un botón, no fijo a un lado.

### Organizar

- **Color de carpeta** para distinguirlas de un vistazo, en la tarjeta y en el lateral.
- **Portadas de cuaderno**: 16 diseños (escolar, espiral, tapa dura, cosido, kraft, libro de cuentas…).
  La portada es solo la miniatura en la biblioteca; no ocupa una página de la nota.
- **Ancho de pantalla**: las notas nuevas se ajustan al ancho y el alto se adapta a la tablet en la que
  las abres.

### Además

- Español e inglés completos, con selector de idioma dentro de la app (Android 13+).
- Sin cuenta, anuncios ni telemetría, y sin permiso `INTERNET`: los datos no salen del dispositivo.
- Se instala aparte (`local.atlasnotes.app`), sin compartir datos con otras versiones.

## Compilar

Requisitos: JDK 21 para ejecutar Gradle (el código apunta a Java 17), Android SDK 36,
NDK 27.0.12077973 y CMake 3.22.1.

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

<details>
<summary><strong>Tests, lint y preflight</strong></summary>

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:testDebugUnitTest :app:lintDebug

# Antes de subir cambios: los mismos controles que la CI
JAVA_HOME=/usr/lib/jvm/java-21-openjdk scripts/ci/preflight.sh
```

El preflight solo falla con incidencias nuevas respecto a `app/lint-baseline.xml`.

</details>

## Cómo se hace

La regla: **el motor de escritura no se toca**. Cambia la interfaz; la escritura, el formato de archivo
y la persistencia quedan como están.

- **Zonas protegidas** (`core/stroke`, `canvas/`, `gl/`, `core/infinite`, `format/`, persistencia y
  JNI/C++): solo cambian con una propuesta aprobada antes.
- **Sin sorpresas**: nada de dependencias nuevas, telemetría ni permiso `INTERNET`.
- **Controlado**: cada cambio pasa un *preflight* local con los mismos controles que la CI.
- **Honesto**: las pruebas físicas se anotan tal cual; lo que no se ha probado queda como **PENDIENTE**.

## Estado

Fase actual: **5 (Tools, 0.5.0)**. Detalle en [`docs/STATUS.md`](docs/STATUS.md) y
[`docs/BACKLOG.md`](docs/BACKLOG.md).

| Fase | Versión | Qué | Estado |
|---|---|---|---|
| 1 | 0.1.0 Origin | Identidad, ES/EN, iconos y barra de herramientas | ✅ Hecha, con CI en verde |
| 2 | 0.2.0 Design | Interfaz Focus: biblioteca, editor y ajustes | ✅ Hecha |
| 3 | 0.3.0 Core | Guardado seguro, tests de caracterización y recuperación | ✅ Cerrada (parcial, por decisión del propietario) |
| 4 | 0.4.0 Canvas | Lienzo infinito: caché, LOD y marcadores | 🚧 En curso; 100.000 trazos abren sin agotar la memoria |
| 5 | 0.5.0 Tools | Regla, post-it, tablas y perfiles de escritura | 🚧 En curso |

**Probado en tablet** (Samsung SM-X400, con S Pen real): escritura con pluma, bolígrafo y lápiz, palma
apoyada, botón del lápiz, subrayador y lazo, deshacer y rehacer, guardar y reabrir, modo oscuro, español
e inglés, texto ampliado 1,5× y vertical.

## Licencia

MIT: ver [`LICENSE`](LICENSE). AtlasNotes parte de [XNotes](https://github.com/shardulvs/xnotes-android)
de Shardul Vikram Singh (también MIT), cuyo aviso de copyright se conserva.
