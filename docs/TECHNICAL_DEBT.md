# Deuda técnica

| ID | Origen | Problema | Impacto | Evidencia | Riesgo | Propuesta | Prioridad |
|---|---|---|---|---|---|---|---|
| TD-01 | heredada | Mapa `toolIcons` duplicado en dos barras | Cambiar un icono en un solo sitio deja las barras incoherentes | `ui/Toolbar.kt:93`, `ui/InfiniteToolbar.kt:62` | bajo | ~~Extraer un único mapa~~ Resuelto el 2026-12-03: `toolIcons()` en `ui/Toolbar.kt`, usado por ambas barras | cerrada |
| TD-02 | heredada | `ui/Editor.kt` tiene 11 k líneas | Cambios de UI ahí son difíciles de revisar | `wc -l` | medio | No refactorizar en fase 1; tocar lo mínimo | baja |
| TD-03 | heredada | `.gitignore` de upstream ignora `CLAUDE.md` y `.claude/` | La guía del agente no se versiona | `.gitignore` l. 1-3 | bajo | Decidir en AN1-02 si se versiona | baja |
| TD-04 | entorno | ~~Toolchain incompleta~~ Resuelto el 2026-12-03 (componentes instalados; usar JDK 21) | — | `BASELINE.md` | — | — | cerrada |
| TD-05 | heredada | `lintDebug` falla: 377 errores (304 `MissingTranslation` de zh-Hans, 56 `LocalContextGetResourceValueCall`, 8 `NewApi`…) sin `lint-baseline.xml` | No se puede usar lint como puerta de "sin errores nuevos" | `BASELINE.md` §Lint | medio | ~~Crear baseline~~ Resuelto el 2026-12-03: `app/lint-baseline.xml` (377 errores heredados); lint falla con cualquier error nuevo | cerrada |
| TD-07 | nueva | Sin selector de idioma dentro de la app en Android 8–12 (siguen el idioma del sistema) | Usuarios de esas versiones no pueden forzar ES/EN | `PreferencesPane.kt` `LanguageChips` | bajo | Si hace falta: preferencia propia + `createConfigurationContext` en `attachBaseContext`, o AppCompat (dependencia nueva, requiere aprobación) | baja |
| TD-08 | heredada | Tamaños y horas con `Locale.ROOT` («1.5 MB» con punto decimal en español) | Cosmético | `ui/ExplorerGroups.kt:206`, `NewNoteScreen.kt:180` | bajo | Usar el locale actual al formatear | baja |
| TD-06 | heredada | 8 `NewApi` con minSdk 26 | Posibles fallos en Android 8–12 (no afectan a la tablet, Android 16) | lint | bajo | Revisar solo si caen en código tocado | baja |
| TD-09 | heredada | Botones de la barra de 36/42 dp en tamaños «Compacta»/«Normal» | Por debajo de los 48 dp recomendados para dianas táctiles | `ui/ToolbarFrame.kt` `barMetrics` | bajo | Valorar en AN1-05 ampliar el área táctil sin cambiar el aspecto | media |
