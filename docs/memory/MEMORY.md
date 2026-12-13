# Memoria del proyecto (hechos estables y decisiones)

## Fases 8 y 9

El reconocimiento usa modelos locales importados fuera del APK. No se permite telemetría ni acceso a red. La variante debug con `-PatlasLab` usa el paquete separado `local.atlasnotes.app.lab`. La prueba de rendimiento solo debe utilizar pizarras sintéticas con permiso del propietario.

Dual queda limitado a debug y a ensayos. El PC es el único servidor y la tablet conserva la autoridad sobre la pizarra. [ADR 0002](../adr/0002-dual-usb.md).

El contenedor de copias de carpetas es `.atlasnotes` v1. Conserva los bytes y extensiones de los documentos. El contrato se mantiene en [FORMAT.md](../FORMAT.md).

## Hechos
- Base: XNotes `f2110141` (0.9.13). Un solo módulo `:app`, `namespace`/`applicationId` `com.xnotes`. Detalle en `docs/phase-1/SOURCE_MAP.md`.
- El checkout de trabajo es `~/Projects/Atlasnotes`; ya tiene `origin` (GitHub del propietario) y `upstream` (shardulvs). No existe otro checkout de XNotes en la máquina.
- La app ya está internacionalizada (strings.xml con 1 115 entradas + zh-Hans parcial, `generateLocaleConfig`). Falta `values-es` y un selector dentro de la app.
- `EditorActivity` es `ComponentActivity` (no AppCompat).
- Los iconos de bolígrafo son cintas en S sin punta; solo se usan en `Toolbar.kt` e `InfiniteToolbar.kt`.
- `StrokePreview` ya dibuja la vista previa con el motor real.
- Datos solo en almacenamiento privado (`filesDir`, `getExternalFilesDir`); sin permiso `INTERNET`.
- Debug ya usa `applicationIdSuffix ".debug"`.

- Tablet: SM-X400, Android 16 / One UI 8.5, 90 Hz. XNotes no está instalada en el usuario 0; el usuario 150 (Carpeta segura) no es accesible por ADB.
- Baseline debug: arranque en frío ~1,9 s, PSS ~174 MB en inicio y ~246 MB en el lienzo, paneo a 90 Hz sin fotogramas perdidos. Detalle en `docs/phase-1/BASELINE.md`.
- El lint heredado falla (377 errores, 304 de `MissingTranslation` por zh-Hans incompleto).

## Decisiones
- 2026-12-03: compilar con JDK 21 (`/usr/lib/jvm/java-21-openjdk`), no con el JDK 27 por defecto. Motivo: Gradle 8.13 no corre sobre 27.
- 2026-12-03: no se hacen commits sin autorización; la documentación de fase 1 queda sin confirmar hasta entonces.
- 2026-12-03 (AN1-02, aprobado por el propietario):
  - `applicationId` = `local.atlasnotes.app` (debug conserva el sufijo `.debug`). `namespace` y paquetes Kotlin siguen siendo `com.xnotes`.
  - Nombre mostrado: AtlasNotes. `versionName` 0.0.1, `versionCode` 1.
  - Icono nuevo por defecto: adaptativo, monograma «A» cuyo trazo central es un plumín, sobre azul sobrio. Los 10 iconos alternativos de XNotes se mantienen en el selector.
  - «Acerca de»: AtlasNotes + «Basado en XNotes de Shardul Vikram Singh» con enlaces al repo original y a la licencia MIT. Se quitan F-Droid y «Star on GitHub».
  - El formato `.xnote` y sus textos («documento .xnote») no se renombran.
  - Implementado: se quitaron además los botones de «Acerca de» que abrían incidencias y patrocinio en el repo de XNotes (los fallos de AtlasNotes no deben ir allí). Se mantienen sin renombrar los identificadores internos (`xnotes-settings` como formato, etiquetas de log, nombres de hilos, librerías nativas, espacio XFDF) por compatibilidad.
  - El icono nuevo ocupa el lugar del «Bubblegum» de XNotes (alias `.MainActivity`); su capa temática reutiliza el primer plano.
- 2026-12-03 (AN1-03):
  - Selector de idioma solo en Android 13+ con `LocaleManager` (sin AppCompat, sin dependencias). En 8–12 la app sigue el idioma del sistema. Opciones: Sistema / English / Español / 简体中文 (cada idioma en su propio nombre). El sistema guarda la elección; no hay preferencia propia.
  - Glosario de herramientas (nombres según comportamiento real): Pen → Bolígrafo, Dashed → Discontinuo, Calligraphy → Caligrafía, Speed → Velocidad, Taper → Afilado, Highlighter → Subrayador, Eraser → Borrador, Pan → Desplazar, Lasso → Lazo, Disappearing ink → Tinta efímera, Tape → Cinta, canvas → lienzo, Preferences → Preferencias, Trash → Papelera.
  - Plurales en español con `one`, `many` y `other` (CLDR); `many` = `other`.
  - Toda traducción nueva debe pasar `tools/i18n/check_translation.py` y quedar completa (lint cuenta `MissingTranslation` como error).
- 2026-12-03 (AN1-05, decisión del propietario, sustituye a «conservar la disposición de XNotes» de `plan.md` §7.2 para la barra):
  - Un único botón **Bolígrafo** en la barra; Continuo, Discontinuo, Punteado, Caligrafía, Velocidad y Afilado pasan a ser «tipos de trazo» dentro de su panel. Subrayador y Borrador siguen como botones propios. Por dentro siguen siendo herramientas distintas (`Tool.id` y `ToolConfig` sin cambios); el panel elige cuál se arma. Punteado = Discontinuo con guion corto.
  - Iconos de boli con la punta del color activo; tres grosores (fino/medio/grueso) junto a los colores en lugar de solo el deslizador.
  - La barra sigue arriba en horizontal por defecto.
  - Permiso para cambiar solo las listas `DEFAULT` y `CANVAS_DEFAULT` de `core/tools/ToolbarLayout.kt` (ruta protegida).
  - Referencia visual aportada: barra vertical estilo Samsung Notes (inspiración, no copia).

- Decisiones del propietario (2026-12-03, AN1-06): AtlasNotes es para usuarios normales (fuera «Texto y código» y «Rendimiento» de Preferencias); barra minimalista sin colores por herramienta ni paneles de grupo, activo con disco gris; sin regla, imagen, vídeo ni tabla a la vista; la franja inferior de formato de texto no debe aparecer nunca.
