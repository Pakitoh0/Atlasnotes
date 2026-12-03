# Mapa de código de XNotes (AN1-01)

> Auditoría del checkout local, 2026-12-03. Commit `f2110141` (XNotes 0.9.13, `versionCode` 74).
> Rutas relativas a `app/src/main/`. Líneas aproximadas (`wc -l`).

## 1. Proyecto y build

| Elemento | Valor real |
|---|---|
| Módulos Gradle | solo `:app` (`rootProject.name = "xnotes"`) |
| Gradle Wrapper | 8.13 (`gradle/wrapper/gradle-wrapper.properties`) |
| AGP / Kotlin | 8.12.3 / 2.2.21 (`gradle/libs.versions.toml`) |
| Compose BOM | 2026.05.01, Material 3 + `material-icons-extended` |
| JVM target | 17 |
| compileSdk / targetSdk / minSdk | 36 / 36 / 26 |
| NDK / CMake | `27.0.12077973` / `3.22.1` (fijados para builds reproducibles de F-Droid) |
| ABIs | arm64-v8a, armeabi-v7a, x86_64 |
| `namespace` / `applicationId` | `com.xnotes` / `com.xnotes` (debug: sufijo `.debug`, `versionName` `-debug`) |
| Variantes | `debug`, `release` (R8 + shrinkResources; firma solo si existe `keystore.properties`) |
| Locales | `androidResources.generateLocaleConfig = true`; `res/resources.properties` → `unqualifiedResLocale=en-US` |
| Nativo | `cpp/CMakeLists.txt`: PDFium vendorizado (`cpp/pdfium`, `pdf_jni.cpp`) y tree-sitter (`ts_jni.c`, `grammars/`) |
| CI | no hay `.github/workflows` (solo `fastlane/` y `fdroid/com.xnotes.yml`) |
| Dependencias | AndroidX core/lifecycle/activity-compose, Compose, coroutines, pdfbox-android, androidsvg, latex (huarangmeng), commonmark. Tests: junit 4, org.json |

## 2. Manifest

- Una sola Activity real: `EditorActivity` (`ComponentActivity`, **no** AppCompat), `singleTask`, maneja `configChanges` de orientación/tamaño/`uiMode` sin recrearse.
- Lanzador: `activity-alias .MainActivity` + 10 alias de iconos alternativos (`.IconCreamRose`…). `platform/AppIcons.kt` los referencia por **nombre de clase** `com.xnotes.*` (namespace, no applicationId).
- Servicios: `platform.PdfExportService` (dataSync), `platform.RecordingService` (microphone).
- Proveedores: `FileProvider` `${applicationId}.fileprovider` y `platform.AppStorageDocumentsProvider` `${applicationId}.documents` (exportado, protegido por `MANAGE_DOCUMENTS`). Autoridades derivadas del applicationId: no colisionan al renombrar.
- Permisos: `RECORD_AUDIO`, `FOREGROUND_SERVICE(_MICROPHONE|_DATA_SYNC)`, `POST_NOTIFICATIONS`. **Sin `INTERNET`.**
- `supportsRtl="false"` a propósito (menús posicionados por coordenadas).

## 3. Paquetes Kotlin (`java/com/xnotes`, 417 ficheros, ~120 k líneas)

| Paquete | Ficheros / líneas | Papel | Zona del plan |
|---|---|---|---|
| `EditorActivity.kt` | 1 / 2 077 | Activity única, arranque, intents | adaptar con cuidado |
| `ui/` | 68 / 42 k | Toda la UI Compose | **permitido** |
| `ui/theme/` | 5 / 598 | `XnotesTheme`, `Palette`, colores dinámicos | permitido |
| `ui/icons/XnotesIcons.kt` | 1 / 418 | Iconos de línea propios (ImageVector) | permitido |
| `ui/glass/` | 5 / 615 | Efecto cristal de la UI | permitido |
| `settings/` | 9 / 1 252 | Modelo y repositorio de preferencias (JSON) | adaptar mínimo |
| `core/tools/` | 5 / 681 | `Tool`, `ToolConfig`, `InkPalette`, `ToolbarLayout` | **contratos: no cambiar IDs** |
| `core/stroke/` | 9 / 3 179 | Motor de trazo (`StrokeEngine`, `Stabilizer`, ribbons) | **protegido** |
| `canvas/` | 31 / 14 k | Lienzo paginado imperativo (`CanvasView`, estado) | **protegido** |
| `gl/` | 21 / 5.5 k | Render GLES 3 del lienzo infinito | **protegido** |
| `core/infinite/` | 21 / 3.9 k | Documento infinito, viewport, índice espacial | **protegido** |
| `format/` | 18 / 8.6 k | Formato `.xnote`, serialización | **protegido** |
| `platform/` | 60 / 10 k | Almacenamiento, servicios, exportaciones PDF, iconos | protegido salvo branding |
| resto de `core/` | ~150 ficheros | modelo, texto, pdf, shapes, plantillas, historial… | protegido |

## 4. Pantallas y componentes UI relevantes

| Fichero | Líneas | Qué es |
|---|---|---|
| `ui/Editor.kt` | 11 138 | Pegamento del cuaderno paginado (estado del editor, acciones) |
| `ui/InfiniteEditor.kt` / `InfiniteInteraction.kt` | 2 459 / 2 062 | Orquestador del lienzo infinito |
| `ui/Toolbar.kt` | 568 | Barra del cuaderno paginado; mapa `toolIcons` (l. 93) y atajos `PAGED_TOOL_KEYS` |
| `ui/InfiniteToolbar.kt` | 184 | Barra del lienzo infinito: **implementación propia** con su **propio** mapa `toolIcons` (l. 62); comparte `ToolbarFrame` y `ToolConfigPopup` |
| `ui/ToolbarFrame.kt` | 576 | Marco común de ambas barras |
| `ui/ToolbarCustomizer.kt` | 462 | Personalizador de barra (dentro de Preferencias) |
| `ui/Popups.kt` | 900 | `ToolConfigPopup` (l. 105): panel del bolígrafo en 3 tarjetas (vista previa+color+grosor / presión y control propio / opacidad, neón, escala) |
| `ui/StrokePreview.kt` | — | Vista previa **con el motor y pintor reales** (gesto fijo). Reutilizable para AN1-04 |
| `ui/Labels.kt` | — | `Tool → R.string.tool_*` (etiquetas localizadas) |
| `ui/Backstage.kt` | 2 462 | Biblioteca / pantalla de inicio (panel "backstage") |
| `ui/Explorer*.kt` | ~2 k | Cuadrícula/lista de la biblioteca |
| `ui/PreferencesPane.kt` | 1 159 | Ajustes generales |
| `ui/SettingsPanel.kt` / `NoteSettingsPanel.kt` | 520 / 1 093 | Panel del engranaje de cada barra |
| `ui/AboutPane.kt` | — | "Acerca de" (marca, enlace F-Droid) |
| `ui/TrayBar.kt`, `TabBar.kt`, `OpenTabs.kt` | — | Pestañas y bandeja a la derecha |

### Iconos de bolígrafos (AN1-04)

- `res/drawable/ic_stroke_{regular,dashed,calligraphy,speed,taper,highlighter}.xml`: vectores 100×100 que dibujan **solo una cinta en S** con el perfil de grosor de cada herramienta. No hay punta ni silueta de instrumento → explica por qué cuesta reconocerlos.
- Se usan en exactamente **dos** sitios: `ui/Toolbar.kt:94-99` e `ui/InfiniteToolbar.kt:63-68` (mapa duplicado). El borrador y el resto usan `XnotesIcons`.
- Rueda rápida: orden en `Tool.wheelOrder`.
- IDs persistidos de herramientas: `Tool.id` (`pen`, `dashed`, `calligraphy`, `speed`, `taper`, `highlighter`, …). **No cambiar.**
- Comportamiento real (para el glosario): `SPEED` = adelgaza con la velocidad (`speedStrength`); `TAPER` = el grosor decrece a lo largo del trazo hasta `taperMinFactor`; `CALLIGRAPHY` = plumín con efecto de dirección (`directionStrength` 0.6); `HIGHLIGHTER` = alfa de render 0.35, opción línea recta.

## 5. Idiomas (AN1-03)

- Ya existe infraestructura: `values/strings.xml` (1 115 `<string>`, 23 `<plurals>`, 2 `translatable="false"`) y `values-b+zh+Hans/strings.xml` (815 strings: traducción parcial).
- Textos incrustados visibles: casi ninguno (`Text("xnotes")` ×3 → branding; `"mm"`; `"F-Droid"`). Resto de literales son etiquetas de portapapeles.
- Español: `values-es/strings.xml` (AN1-03), completo. Selector en Preferencias → General (`LanguageChips` en `ui/PreferencesPane.kt`, `LocaleManager`, solo API 33+). Validador: `tools/i18n/check_translation.py <base> <traducción>`.
- `@string/selected` también sobrescribe el string privado de Compose (descripción de estado «seleccionado» de TalkBack): mantenerlo genérico en cada idioma.

## 6. Datos y aislamiento (AN1-02)

- Documentos en `/sdcard/Android/data/<applicationId>/files/Notes/` (cuadernos `.xnote`, lienzos `.xcanvas`), verificado en tablet.
- Todo es almacenamiento privado de la app: `filesDir/config/*.json` (ajustes, estados de vista, metadatos), `filesDir/{recordings,templates,fonts,pdfexport,pdfcommit}`, `tabs.json`, y `getExternalFilesDir(null)` en `AppStorageDocumentsProvider`. Cambiar `applicationId` aísla los datos (por confirmar en tablet).
- Referencias literales a `com.xnotes` que dependen del **paquete Kotlin** (se quedan): alias en `AppIcons.kt`. Que dependen del **producto**: `AboutPane.kt:63` (`FDROID_URL`), textos "xnotes".

## 7. Tests

- 232 ficheros en `app/src/test` (JVM, junit 4), concentrados en `core/` (model 41, text 20, pdf 20, infinite 19, shapes 14…), 2 en `ui/theme`. Sin `androidTest`.
- Sin ejecutar todavía (ver `BASELINE.md`).
