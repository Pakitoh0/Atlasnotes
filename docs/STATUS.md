# Estado de AtlasNotes

Fase 1 — Origin / UI Refresh (0.1.0). Plan: [`plan.md`](../plan.md).

| ID | Tarea | Estado |
|---|---|---|
| AN1-01 | Auditoría, compilación y baseline | DONE (salvo pruebas físicas con S Pen: PENDIENTE del propietario) |
| AN1-02 | Fork, identidad, instalación independiente | DONE salvo escritura con S Pen (PENDIENTE) y aprobación final del icono |
| AN1-03 | ES/EN y selector de idioma | DONE salvo revisión del texto por el propietario y textos grandes/vertical/pantalla dividida (PENDIENTE) |
| AN1-04 | Iconos de bolígrafos y panel | EN CURSO: iconos de línea integrados (build y 2 768 tests en verde); panel de ajustes (§6.2) y prueba en la tablet PENDIENTE |
| AN1-05 | Toolbar y editor | TODO |
| AN1-06 | Biblioteca, ajustes, tema, accesibilidad | TODO |
| AN1-07 | CI, validación física, APK | EN CURSO: CI montada (scope guard, ES/EN, lint con baseline, tests, APK; preflight local en verde). Primer run en GitHub, `candidate.yml` y validación física PENDIENTE |

## Gates

| Gate | Estado |
|---|---|
| G1 checkout identificado + compilación original | **Superado**: compila, 2 768 tests en verde, APK instalado y medido en la tablet. Lint falla con 377 errores heredados (documentados). Commit probado originalmente: desconocido. Pruebas S Pen: PENDIENTE |
| G2 coexistencia e identidad | **Superado salvo escritura**: `local.atlasnotes.app.debug` convive con `com.xnotes.debug`, datos aislados (`Notes/` propio), lienzo creado y presente tras forzar cierre. Escribir/guardar/reabrir con trazos: PENDIENTE (S Pen) |
| G3 español e inglés | **Superado salvo revisión física completa**: 1 135/1 135 entradas con placeholders y plurales validados (`tools/i18n/check_translation.py`); compila; lint sin errores ni avisos nuevos; ES/EN/sistema probados en la tablet, se conserva tras reinicio, sin bucle de recreación. Pendiente: revisar con texto grande, vertical y pantalla dividida |
| G4–G6 | TODO |

## Siguiente paso

AN1-04: probar los iconos nuevos en la tablet (ambas barras, claro/oscuro, 24 dp) y seguir con el panel de ajustes del bolígrafo (`plan.md` §6.2, `ui/Popups.kt` `ToolConfigPopup`).
