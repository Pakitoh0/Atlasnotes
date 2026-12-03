# AN2-00 — Inventario de continuidad

Fecha: 2026-12-03 · Rama `main` @ `11d6790` · sin tags · remoto `origin` (Pakitoh0/Atlasnotes) · plan.md rev. 3.1.
Método: lectura de Git, Gradle y búsqueda en código (`grep`). **«Código presente» no es VERIFIED**: nada de lo de abajo se ha probado en el editor infinito salvo lo indicado.

## Estado base
- `applicationId` efectivo: `local.atlasnotes.app` (debug: `.debug`). `versionName` `0.0.1`, `versionCode` 1. `namespace` sigue siendo `com.xnotes` (a propósito: los alias de icono lo usan). `SOURCE_MAP.md` §1 aún dice `com.xnotes`: es el valor original de XNotes, no el del fork.
- Base XNotes `f2110141` (0.9.13). Sin Folio ni Codex en código ni docs activos (solo la regla «nada de Folio» en `CLAUDE.md`).
- Fase 1: commits hasta `11d6790`; CI en verde en GitHub para AN1-04 y AN1-05; preflight local verde (2 775 tests); lint con baseline (377 heredados). S Pen: pruebas hechas por el propietario, sin resultados detallados → no se marcan métricas.
- Pendiente de fase 1 con evidencia: vertical, pantalla dividida, TalkBack, protección de `main`, CI del último push, APK candidato (workflow `candidate.yml` lanzado, resultado `PENDING`).

## F01–F27 (evidencia en código, editor infinito vs paginado)
Leyenda: HEREDADA = existe en XNotes · ADAPTAR = existe pero falta en el infinito o en el diseño del plan · NUEVA = no hay código · estado de verificación: `PENDING` salvo nota.

| ID | Herramienta | Clase | Notas de evidencia |
|---|---|---|---|
| F01 | Bolígrafo | HEREDADA | `Tool.PEN` + `core/stroke`; un solo botón con tipos desde AN1-05 |
| F02 | Pluma estilográfica | ADAPTAR | existen `CALLIGRAPHY`/`TAPER`; falta confirmar equivalencia con «pluma» |
| F03 | Lápiz | ADAPTAR | no hay `Tool` de lápiz con textura; evaluar sobre `SPEED`/`DASHED` |
| F04 | Subrayador | HEREDADA | `Tool.HIGHLIGHTER` |
| F05 | Borrador trazo/píxel | HEREDADA | `Tool.ERASER`; `EraseSession` en `core/infinite` |
| F06 | Colores y grosores favoritos | ADAPTAR | grosores rápidos y colores en 2.ª barra (AN1-05/06); sin «favoritos» persistentes como tales |
| F07 | Lazo | HEREDADA | `Tool.LASSO`, en la barra infinita |
| F08 | Post-it | ADAPTAR | nota adhesiva solo en notas (AN1-06); no en el infinito |
| F09 | Cuadros de texto | HEREDADA | `Tool.TEXT_BOX`; confirmar en el infinito |
| F10 | Figuras | HEREDADA | `Tool.SHAPE`, `ShapeItem` en infinito |
| F11 | Flechas y conectores | HEREDADA | `ConnectorDraft`/`Connector` en infinito y paginado |
| F12 | Imágenes | HEREDADA | `ImageItem`; recorte en `CropOverlay` |
| F13 | Regla y transportador | ADAPTAR | hay referencias en el paginado, ninguna en el infinito |
| F14 | Tablas | ADAPTAR | referencias a «table» en ambos; por confirmar si son tablas de usuario o de otra cosa |
| F15 | Puntero láser | HEREDADA | notas (AN1-06) y lienzo (AN2-04) |
| F16 | Cinta | HEREDADA | `Tool.TAPE`, en la barra infinita |
| F17 | PDF | HEREDADA | `core/pdf`, PDFium; modos y pantalla dividida por auditar (fase 6) |
| F18 | Escritura a texto | NUEVA | sin proveedor de reconocimiento (fase 8) |
| F19 | Fórmulas a LaTeX | NUEVA | solo hay render LaTeX, no reconocimiento (fase 8) |
| F20 | Corrección de figuras | NUEVA | fase 8 |
| F21 | Tarjetas | NUEVA | sin código «flashcard» (fase 7) |
| F22 | Minimapa | HEREDADA | referencias en `InfiniteEditor`/`gl` |
| F23 | Marcadores de zonas | HEREDADA | `Waypoint` (vistas guardadas con nombre) en el infinito; `PageMarks` en el paginado |
| F24 | Fondos | HEREDADA | cuadrícula/puntos en ambos; independencia de la extensión por medir |
| F25 | Deshacer/rehacer | HEREDADA | `core/history` |
| F26 | Modo concentración | ADAPTAR | existe «focus»; salida accesible por comprobar |
| F27 | Barra personalizable | ADAPTAR | `ToolbarLayout` + ocultar herramientas; faltan flotante, radial, perfiles y reordenar |

Resumen: HEREDADA 13 · ADAPTAR 10 · NUEVA 4. Los ADAPTAR de lienzo (F08, F13, F15) son el trabajo real de las fases 2–5.

## Pruebas disponibles
`scripts/ci/preflight.sh` (scope guard, ES/EN, lint, 2 775 tests JVM, APK, informes). No hay tests instrumentados (`androidTest`), ni Macrobenchmark.

## Riesgos
1. Casi todo lo diseñado en AN1-05/06 vive en el editor paginado («notas»); el plan exige validar el editor infinito.
2. `Editor.kt` de 11 k líneas (TD-02) mezcla UI y estado: cualquier cambio de barra roza código grande.
3. `plan.md` y `CLAUDE.md` están fuera de git (`.gitignore`).
4. Objetivos táctiles de 36/42 dp (TD-09).

## Decisión de entrada a AN2-01
Sin bloqueos críticos de datos. AN2-01 puede empezar.

## Seguimiento
- 2026-12-03: F15 (láser) ya está también en el lienzo (AN2-04); F23 corregido: los `Waypoint` son marcadores del lienzo.
