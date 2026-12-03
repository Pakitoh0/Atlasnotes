# Handoff
- Fecha / sesión: 2026-12-03, sesión 2
- Rama y commit: `main` @ `efc7952` (en GitHub). AN1-04 (iconos) y la CI van en el commit de esta sesión. `plan.md` y `CLAUDE.md` fuera de git por `.gitignore`.
- Tarea y estado: AN1-04 DONE salvo pruebas con S Pen real (propietario). CI en verde en GitHub (run 47104316822). Cambio de accesibilidad en `ui/Toolbar.kt` (estado de herramienta para TalkBack) probado en la tablet, **sin commit**.
- Cambios realizados: 6 `res/drawable/ic_stroke_*.xml` nuevos (estilo de línea 24×24, trazo 2, punta distinta por herramienta + muestra en la línea de base para Bolígrafo, Discontinuo, Velocidad y Afilado), generados por `tools/icons/gen_pen_icons.py`; `toolIcons()` único en `ui/Toolbar.kt`, usado también por `ui/InfiniteToolbar.kt`. Bocetos: `docs/phase-1/an1-04-bocetos.png`.
- Pruebas ejecutadas / resultado: `:app:assembleDebug` OK; `:app:testDebugUnitTest` 2 768 tests, 0 fallos. Lint no ejecutado.
- Pruebas físicas pendientes: iconos en la tablet (ambas barras, claro/oscuro, favoritos/menús donde aparezcan); S Pen (todas las de `BASELINE.md`).
- CI: `scripts/ci/preflight.sh` reproduce en local lo mismo que `.github/workflows/ci.yml` (ver `docs/phase-1/CI_BASELINE.md` y `CI_LOG.md`). Revisar el primer run en GitHub Actions. Pendiente: `actionlint`, `candidate.yml`, protección de rama.
- Bloqueos y deuda: TD-07, TD-08. TD-01 y TD-05 cerradas.
- Próxima acción concreta: commit del cambio de accesibilidad si se autoriza; después AN1-05 (bocetos de barra/editor para aprobación).
- En la tablet: AtlasNotes 0.0.1-debug con este APK; `com.xnotes.debug` ya no está instalada en el usuario 0; lienzo de prueba `untitled_1` con 2 trazos cruzados. Pruebas con `adb shell input stylus` (el dedo solo desplaza).
- Idea aplazada: teñir la punta del icono con el color activo (como la referencia del propietario); requiere tocar `ToolbarIcon`.

- AN1-05 (2026-12-03): barra con un solo bolígrafo y tipos de trazo integrada y probada en la tablet, **sin commit**, pendiente de críticas del propietario. Ver `docs/phase-1/DESIGN.md` §AN1-05 y `TEST_REPORT.md` §AN1-05. En la tablet se restablecieron las barras xnote/xcanvas y existe el lienzo de prueba `prueba_an105`.

- AN1-06 (2026-12-03): Preferencias reorganizadas (opción A) y tarjetas de biblioteca, probado en la tablet, preflight en verde, **sin commit**. Ver `DESIGN.md` §AN1-06. El propietario ha enviado referencias de barra (dos niveles, sin regla, imagen, vídeo ni tabla) para ideas de la siguiente iteración.
- AN1-06 terminado y con preflight en verde, **sin commit** (falta autorización): Preferencias, biblioteca, barra v2 (segunda barra, nota adhesiva, láser), franja de formato eliminada. Nota de prueba `untitled_2` creada en la tablet. Siguiente: AN1-07.
- Pruebas a fondo de AN1-06 en la tablet (2026-12-03): 7 fallos encontrados y arreglados (ver `TEST_REPORT.md` §AN1-06 pruebas a fondo), monkey 7 500 eventos sin cierres. Sin commit. Tablet bloqueada al final: falta restablecer Preferencias (monkey cambió el acento).

- 2026-12-03 (cierre): commits `f7c2634` (boli anunciado como «Bolígrafo») y `eaedc77` (carpetas de primer nivel en el lateral de Inicio; probado en tablet; preflight verde). Acento de la tablet ya en Cobalto, no hizo falta restablecer. Texto grande (font_scale 1.5) en Inicio horizontal: sin cortes graves, etiquetas truncadas con «…». Vertical NO verificado (la rotación forzada por ajustes no giró la pantalla). PENDIENTE: vertical, pantalla dividida, TalkBack, S Pen, `actionlint`, protección de `main`, `candidate.yml`, comprobar CI de `e7c034a`/nuevos commits. Idea: subcarpetas desplegables y carpetas en el riel.
