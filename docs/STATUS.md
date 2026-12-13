# Estado de AtlasNotes

## Fases 8 y 9 · 2026-12-13

- [Fase 8](phase-8/AN8-06_CIERRE.md). Reconocimiento local ES/EN, vista previa e inserción de fórmulas y corrección de figuras. La evaluación sintética anterior obtuvo 12/12 fórmulas y 9/12 líneas. Falta validar escritura real.
- [Fase 9](phase-9/AN9_RENDIMIENTO.md). 0.9.0 en evaluación. La medición de cambios del documento mejora. Apertura completa y memoria de las pizarras grandes siguen fuera del objetivo. Gate abierto.
- La fase 7 se retiró del plan por decisión del propietario. Su trabajo local permanece separado.
- [Dual experimental](dual/STATUS.md). Transporte USB local con autorización por pizarra en debug. El estado de la sesión es independiente del guardado y su evaluación queda separada del gate 0.9.

## Fase 6 · Documentos y exportación · 2026-12-12

Alcance acordado implementado. Verificación física de la restauración **PENDIENTE**.

- AN6-01 · [Auditoría de partida](phase-6/AN6-01_AUDITORIA.md).
- AN6-05 · PNG/JPEG de notas y pizarras y PDF A4 paginado de pizarras (`e5054ff`). El propietario dejó fuera SVG, Markdown, región/escala y AN6-02/03/04.
- AN6-06 · [Formato editable y copia de carpetas](FORMAT.md). La biblioteca conserva extensiones actuales y antiguas y restaura en una carpeta nueva.
- AN6-07 · Cerrado según el propietario. Regresión local con 2946 pruebas JVM sin fallos, lint y APK debug. Los resultados físicos anteriores de exportación no cubren la restauración.

## Histórico

**2 — Design (0.2.0)**. Plan: [`plan.md`](../plan.md). Tareas y estado en [`BACKLOG.md`](BACKLOG.md).

| ID | Tarea | Estado |
|---|---|---|
| AN2-00 | Continuidad e inventario | DONE (`docs/phase-2/AN2-00_INVENTARIO.md`) |
| AN2-01 | Sistema de diseño y mapa de pantallas | DONE (`docs/design/DESIGN_SYSTEM.md`) |
| AN2-02 | Biblioteca y organización | DONE. Subcarpetas desplegables, navegación a tres niveles y operaciones anidadas verificadas en la tablet. |
| AN2-03…06 | Editor, barras, paneles y ajustes | Implementación parcial. Resultados y carencias por criterio en el [plan, §5.2](../plan.md). |
| AN2-07 | Validación y candidato 0.2 | Gate pendiente. El 08/12/2026 pasaron 2.777 tests, lint sin incidencias nuevas y build debug. El APK local coincide con el instalado en la tablet. |

## Fase 1 — Origin / UI Refresh (0.1.0)

| ID | Tarea | Estado |
|---|---|---|
| AN1-01 | Auditoría, compilación y baseline | DONE (salvo pruebas físicas con S Pen: PENDIENTE del propietario) |
| AN1-02 | Fork, identidad, instalación independiente | DONE salvo escritura con S Pen (PENDIENTE) y aprobación final del icono |
| AN1-03 | ES/EN y selector de idioma | DONE salvo revisión del texto por el propietario y textos grandes/vertical/pantalla dividida (PENDIENTE) |
| AN1-04 | Iconos de bolígrafos y panel | DONE salvo presión/palma/botón con S Pen real (PENDIENTE del propietario). Iconos integrados, panel auditado, herramienta activa anunciada por accesibilidad; probado en la tablet |
| AN1-05 | Toolbar y editor | DONE (commit 330789b) salvo pruebas con S Pen real (PENDIENTE del propietario) |
| AN1-06 | Biblioteca, ajustes, tema, accesibilidad | DONE salvo revisión física (vertical, pantalla dividida, TalkBack, S Pen real): Preferencias con índice, biblioteca, barra v2 minimalista con segunda barra, nota adhesiva y láser (commit e7c034a) |
| AN1-07 | CI, validación física, APK | EN CURSO: CI montada (scope guard, ES/EN, lint con baseline, tests, APK; preflight local en verde). CI en verde en GitHub (AN1-04/05); `candidate.yml` escrito (manual, APK debug, sin commit). Pruebas con S Pen: hechas por el propietario (2026-12-03, resultados sin detallar). Vertical, pantalla dividida y TalkBack PENDIENTE |

## Gates

| Gate | Estado |
|---|---|
| G1 checkout identificado + compilación original | **Superado**: compila, 2 768 tests en verde, APK instalado y medido en la tablet. Lint falla con 377 errores heredados (documentados). Commit probado originalmente: desconocido. Pruebas S Pen: PENDIENTE |
| G2 coexistencia e identidad | **Superado salvo escritura**: `local.atlasnotes.app.debug` convive con `com.xnotes.debug`, datos aislados (`Notes/` propio), lienzo creado y presente tras forzar cierre. Escribir/guardar/reabrir con trazos: PENDIENTE (S Pen) |
| G3 español e inglés | **Superado salvo revisión física completa**: 1 135/1 135 entradas con placeholders y plurales validados (`tools/i18n/check_translation.py`); compila; lint sin errores ni avisos nuevos; ES/EN/sistema probados en la tablet, se conserva tras reinicio, sin bucle de recreación. Pendiente: revisar con texto grande, vertical y pantalla dividida |
| G4 iconos y panel de escritura | **Superado salvo S Pen real**: cada icono arma su herramienta, `Tool.id`/`ToolConfig` sin cambios, trazo guardado y reabierto con SHA idéntico, sin regresión de arranque ni memoria (`TEST_REPORT.md` §AN1-04) |
| G5–G6 | TODO |

## Siguiente paso

UI Focus (prototipo AtlasNotes-UI-Focus) aplicada a biblioteca, editor y ajustes (2026-12-08); pendientes vertical, TalkBack y tema con sistema oscuro.

Reanudar en **AN2-03** y validar el estado de guardado y el flujo de concentración del lienzo. En paralelo queda el cierre de AN1-07, con las pruebas físicas pendientes y la comprobación del candidato 0.1.0.
