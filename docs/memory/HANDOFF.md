# Handoff

**2026-12-13 · Rama `codex/fases-8-9`**. Consultar el [informe de rendimiento](../phase-9/AN9_RENDIMIENTO.md). Antes de aceptar 0.9, resolver el coste de construir la escena completa, medir en condiciones comparables la latencia física, los plazos de presentación y el consumo, y repetir con documentos mixtos y PDF. Mantener el reconocimiento sin red. La fase 6 ya se integró. La verificación física de restauración sigue pendiente.

Dual se incluye en esta misma rama. Ver [pruebas y próximos pasos](../dual/TEST_REPORT.md). No usar documentos personales hasta validar persistencia, recuperación y revocación bajo fallos.

## Histórico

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

- 2026-12-03 (fase 2): AN2-01 hecho (`docs/design/DESIGN_SYSTEM.md` + `an2-01-pantallas.jpg`). AN2-04 parcial: el lienzo tiene la 2.ª barra (`CanvasPenBar` en `ui/PenBar.kt`) y el láser; `CANVAS_DEFAULT` oculta COLORS y añade LASER tras SHAPE (protegido, aprobado por el propietario; excepción ampliada en `ci/policy.json`); anclaje encadenado en `insertMissing`. Probado en la tablet: tipos, grosor, color, subrayador, láser (rastro, dedo desplaza, boli lo apaga). **Sin commit.** En la tablet: barra del lienzo restablecida al nuevo predeterminado; en `prueba_an105` queda un trazo discontinuo verde azulado mío (deshacer pendiente) y dos manchas de subrayador que no hice yo (alguien usaba la tablet a la vez); captura `Screenshot_20261203_232004_AtlasNotes.jpg` creada por el sistema. Siguiente: AN2-02 (subcarpetas) o AN2-06 (48 dp).
- 2026-12-03 (propietario): «Desplazar» y «Seleccionar» sobran: el dedo desplaza y el **lazo** selecciona de las dos formas. Hecho: el botón del lazo muestra la selección en uso (`rememberSelectionTool`) y su 2.ª barra ofrece «Lazo libre» / «Rectángulo» (`Tool.LASSO` / `Tool.SELECT`, sin cambiar ids). `CANVAS_DEFAULT` oculta PAN y SELECT (en notas ya lo estaban). Strings `selection_freehand`/`selection_rectangle` (EN/ES/zh).

- 2026-12-08 (AN2-02): el lateral de Inicio reutiliza la navegación del explorador para entrar en subcarpetas. Cada rama se carga al desplegarla. En la SM-X400 se creó `QA-AN202/QA-Hija/QA-Nieta`, se navegó a tres niveles, se renombró la carpeta intermedia, se copió su árbol a `QA-Destino` y se verificó que original y copia conservasen la nieta. Se trasladó `QA-Mover` a `QA-Destino`, se envió a la papelera y se restauró en su destino original. Las pruebas usaron carpetas sintéticas.
- Validación final AN2-02: el APK debug instalado coincide con el local (SHA-256 `dd235c00f883638429cad912a9d6b2ee2b108779946be138a003dda3e0c84be8`). Compilación, 2.777 tests JVM, lint sin incidencias nuevas y 1.122 entradas ES/EN comprobadas. La carpeta restaurada reaparece en su rama sin reiniciar. Árbol revisado en claro/oscuro y en el panel compacto simulado; allí solo se muestra el primer tramo de la ruta en el ancho probado. Se recuperaron el tamaño de pantalla y el tema originales. La carpeta sintética `QA-AN202` quedó en la papelera. Siguiente: AN2-03.

- 2026-12-08 (Focus, paso 1/3, Claude): el propietario pide aplicar `AtlasNotes-UI-Focus/` al pie de la letra, pantalla a pantalla, integrando las funciones que ya tiene la app. Hecha la **biblioteca**: `ui/FocusLibrary.kt` (barra superior, lateral, tarjetas de carpetas y pizarras) e `ui/icons/FocusIcons.kt` (44 iconos generados del HTML). Integra subcarpetas, papelera, notas, importar PDF, renombrar, compartir, exportar y favoritas (= notas fijadas). Inicio con carpeta elegida la usa (`Backstage.kt`). 17 strings `focus_*` EN/ES/zh. Tablet: preset Focus elegido; probado crear/abrir/volver, carpeta, Atrás, favorita, menú largo y papelera con «Deshacer» (`QA-Focus` quedó en la papelera). Preflight PASS (2.778 tests, lint sin nuevos, APK `850b5ca4…` instalado). **Sin commit**, encima de los cambios de Codex sin commit. Siguiente: revisión del propietario → paso 2 (editor: cabecera y barra con etiquetas) → paso 3 (Ajustes en tarjetas). PENDIENTE: oscuro, vertical/compacto y TalkBack de la biblioteca.

### 2026-12-08 · Focus paso 2: editor + «Nuevo» nota/pizarra
- Biblioteca: «Nuevo» y la tarjeta «Crear» abren menú Nota / Pizarra / Importar PDF; textos «Notas y pizarras».
- Editor (nota y lienzo): `FocusChrome` en `EditorActivity` = cabecera de documento + `FocusToolbar` (FocusEditorBar.kt) con siluetas de boli etiquetadas, 6 colores, Post-it/Texto/Figura y «Más». Segundo toque abre los popups existentes. Concentración oculta la barra.
- Lienzo: Post-it y Texto deshabilitados (el motor no los tiene; `core/infinite` protegido).
- `CanvasDocumentHeader` de Codex queda sin usar en InfiniteToolbar.kt (no se revirtió).
- Probado en tablet: menú Nuevo, crear nota, trazo, color, deshacer, panel de tinta, «Más», concentración. Preflight PASS (2778 tests). Sin commit.
- Pendiente: paso 3 Ajustes (settings.png), modo oscuro, vertical, TalkBack.

### 2026-12-08 · Focus paso 3: Ajustes
- `FocusSettings.kt`: pantalla de settings.png (barra con volver + marca, lateral «Preferencias», tarjetas). Cada fila usa una preferencia real: idioma (API 33+), tema oscuro, tamaño de página, rechazo de palma (= !fingerDraws), botón lateral borrador, formas automáticas, copia/restaurar ajustes, pantalla encendida, versión.
- Filas del prototipo sin función real sustituidas (presión global, perfil adaptativo, reconocimiento offline).
- «Todos los ajustes», Papelera y Acerca de se abren dentro del mismo marco (panes existentes).
- Probado en tablet: tema oscuro, sub-páginas, General, volver. Preflight PASS. Sin commit.
- Pendiente: revisión de usabilidad con los «34 casos» (el usuario debe indicar dónde están), vertical, TalkBack.
- Revisión con las 10 heurísticas de Nielsen (artículo de Semrush que pasó el usuario; no hay «34 casos»): lienzo sin Post-it/Texto muertos; iconos propios para Discontinuo/Velocidad; tema oscuro que vuelve a «Sistema»; botón lateral con selector (Borrador/Desplazar/Seleccionar/Ninguno); lateral de Ajustes marca la sección; fuera eslóganes genéricos y la etiqueta duplicada. Preflight PASS.

### 2026-12-09 · Integración de requirements.md
- `CLAUDE.md` ahora enlaza `requirements.md` (matriz de skills, contrato de navegación, DoD) y fija la precedencia. `PRODUCT.md` creado con `/impeccable init` (plataforma android; sin estética, sin commit).
- Skills comprobadas (existen sus `SKILL.md`): impeccable, ui-ux-pro-max, mobile-app-uiux-pro-max (en `.claude/skills/`); android-skills y skills Android en `~/.claude/skills/`; frontend-design y unslop (plugins). Falta `atlasnotes-ux` (opcional, no se crea).
- Siguiente: AN2-03 (Impeccable + Android Skills): validar guardado visible y entrada/salida de concentración; luego cierre del gate 0.2 y AN1-07. Commits siguen requiriendo autorización.

### 2026-12-09 · Selección múltiple en la biblioteca Focus (hallazgo del propietario)
- Hueco: `FocusLibrary` perdió la selección del explorador antiguo. Añadida: «Seleccionar» en el menú largo de tarjetas y carpetas; con selección activa, toque y pulsación larga marcan/desmarcan; marca con check + borde 2 dp (no solo color) y `semantics.selected`; barra reutilizada `SelectionBar` con Seleccionar todo, Mover (reutiliza `FolderPickerDialog` + `moveEntriesInto`), Compartir (solo archivos) y Papelera/Borrar (`trashEntries`, con Deshacer); Atrás y cambiar de vista/búsqueda limpian la selección. String `focus_select` EN/ES/zh.
- Skills: ninguna cargada (reutiliza componentes existentes; diseño ya cubierto por Focus). Pruebas: compila (`compileDebugKotlin`), i18n pendiente de ver resultado. PENDIENTE: tests, preflight, probar en tablet (pido permiso), TalkBack, vertical. Sin commit.
- Validación (2026-12-09): preflight PASS (2.778 tests, lint sin nuevos, APK). Tablet SM-X400: «Seleccionar» desde menú largo, marca con check, barra con contador/Seleccionar todo, selector «Mover 2 elementos a», Atrás cierra el diálogo y luego vacía la selección. NO probado: mover/borrar reales, carpetas seleccionadas, oscuro, vertical, TalkBack.
- Decisión del propietario: el icono del launcher es la marca de las montañas del prototipo Focus (`FocusIcons.logo`) en blanco sobre `#3C69D8` (`ic_launcher_foreground.xml`, `ic_launcher_background`). Sustituye al monograma «A» con plumín (AN1-02); queda aprobado por el propietario. Los 8 alternativos no cambian. Sin commit.
- Decisión del propietario (2026-12-09): la pulsación larga en una tarjeta o carpeta de la biblioteca **selecciona directamente** (sin menú, como Samsung Notes). Con un solo elemento marcado, la barra añade ⋮ con Abrir, Renombrar, Favorita, Guardar copia y Exportar PDF. El menú largo del lateral (carpetas) no cambia. Probado en la tablet (horizontal): selección con una pulsación larga y ⋮ visible. Nota menor: «1 seleccionados» usa la cadena `n_selected` existente (sin plural). Sin commit.
- Plural «1 seleccionado» (n_selected ahora plurals EN/ES/zh). Preflight PASS (2.778 tests). Sin commit.
