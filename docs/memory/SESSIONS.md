# Sesiones

## 2026-12-13 · Reconocimiento local y rendimiento

- Se aislaron las fases 8 y 9 sobre la base de main. Se preservó el trabajo local ajeno y se excluyó la fase 7.
- Revisión de pizarra y ajustes con Impeccable, Android Profiler y Android Gradle Build Test. Las acciones de reconocimiento usan la selección existente, ofrecen revisión y cancelación y mantienen la tinta salvo sustitución explícita. Los perfiles de rendimiento son automáticos. No se añaden controles permanentes al editor.
- La medición inicial reveló que el último lote de trazos podía quedar sin publicar. El ensayo exige ahora contar todos los trazos y ver tinta durante el desplazamiento. Resultados y limitaciones en [AN9](../phase-9/AN9_RENDIMIENTO.md). Pendientes S Pen real, TalkBack, temas y orientaciones.
- Dual se incorporó a la misma PR por decisión del propietario. La cabecera de pizarra ofrece un diálogo de prueba con clave, aviso de límites y lectura por defecto. El navegador mantiene cámara propia y distingue aceptación en memoria de guardado local. Revisión de interfaz con Impeccable. [Resultados](../dual/TEST_REPORT.md).

### 2026-12-12 · AN6-06 · objetivo 0.6

- Biblioteca (`FocusLibrary`, `Backstage`, `EditorActivity`) y lote en `Editor`. Revisión con `impeccable` y `android-gradle-build-test`. Crear copia desde la selección y restaurar desde «Nuevo» reutiliza menús, etiquetas y progreso cancelable sin ocupar el editor. La restauración avisa de omisiones. Se descartan copias parciales.
- Se aisló la exportación de AN6-05 y la copia de AN6-06 de los demás cambios locales. Dos excepciones de revisión autorizadas en CI para `CanvasPaging.kt` y `ExportZip.kt`.
- Preflight con JDK 21, 2946 pruebas JVM sin fallos (21 de copias), lint, APK debug y recursos ES/EN correctos. Los documentos históricos recuperan páginas, marcadores y trazos. Sin capturas nuevas. PENDIENTE en tablet el flujo SAF, cancelación, TalkBack, orientación y temas claro/oscuro. Siguiente paso en HANDOFF.

- **2026-12-03 · S1 · AN1-01:** inventario git y del entorno, mapa de código y estructura documental. Se instalaron SDK 36, NDK 27 y CMake. Compila; 2 768 tests en verde; lint falla con errores heredados. APK debug instalado en la tablet y baseline de arranque, memoria y paneo registrada. Sin cambios de código.
- **2026-12-03 · S1 · AN1-02:** rama `atlasnotes/phase-1` y etiqueta `atlasnotes-origin`. Identidad aplicada (id, nombre, versión, «Acerca de», icono «A» con plumín). Build, tests y lint sin regresiones; convive con XNotes y tiene datos aislados en la tablet. Confirmado en un commit.
- **2026-12-03 · S1 · AN1-03:** `values-es` completo (1 135 entradas) con validador propio, selector de idioma (API 33+) en Preferencias. Build, tests y lint sin regresiones; ES/EN probados en la tablet. Sin commit.
- **2026-12-03 · S2 · AN1-04 (iconos):** README rediseñado y repo subido a GitHub (`plan.md` fuera, ignorado). Bocetos v1 (silueta + muestra) descartados por el propietario; v2 en estilo de línea como `XnotesIcons`, aprobados e integrados (`tools/icons/gen_pen_icons.py` genera los 6 `ic_stroke_*`). Mapa `toolIcons` unificado (TD-01). Build y 2 768 tests en verde. Sin probar en la tablet. Sin commit.
- **2026-12-03 · S2 · CI (CI-CD.md):** `ci/policy.json`, `ci/toolchain.env`, `scripts/ci/` (scope guard, informes, preflight y 14 pruebas), `app/lint-baseline.xml` (TD-05), `.github/workflows/ci.yml` y plantilla de PR. Preflight local en verde. `plan (1).md` y `CI-CD.md` ignorados en git.
- **2026-12-03 · S2 · Validación en tablet:** CI de GitHub en verde tras corregir `GITHUB_ENV`. TalkBack anuncia la herramienta activa (`ToolbarIcon.active: Boolean?`). En la SM-X400: iconos en claro/oscuro, cada herramienta arma su tipo, trazo guardado y reabierto, sin regresión de arranque (1 870 ms) ni PSS (170/237 MB); APK +3,2 MB. S Pen real pendiente.
- **2026-12-03 · S2 · AN1-05:** decisiones del propietario (un solo boli, barra arriba, permiso en `ToolbarLayout`). Cuatro alternativas evaluadas por usabilidad; integrada variante B (tipos en el panel), color del boli, grosores, islas y anillo. Preflight y tablet en verde; sin commit.
- **2026-12-08 · Focus UI:** prototipo AtlasNotes-UI-Focus aplicado: biblioteca (Nuevo → Nota/Pizarra/PDF), cabecera y barra etiquetada del editor en notas y lienzos, pantalla de Ajustes con Todos los ajustes/Papelera/Acerca de. Revisión con las 10 heurísticas de Nielsen. Probado en SM-X400; preflight PASS. Pendiente: vertical, TalkBack, tema con sistema oscuro.
