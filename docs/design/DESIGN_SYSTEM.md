# Sistema de diseño de AtlasNotes (AN2-01)

Fecha: 2026-12-03 · base `main` @ `11d6790` · capturas propias en la Galaxy Tab S10 Lite (SM-X400, 2112×1320, horizontal).
Describe **lo que hay en el código**, no un objetivo. Las reglas marcadas **Regla** son las que siguen las tareas AN2-02…06.

![Mapa de pantallas](an2-01-pantallas.jpg)

## 1. Principios
1. **Para personas normales** (decisión del propietario): nada de opciones técnicas a la vista; lo avanzado, en «Personalizado» o fuera.
2. **Minimalista**: iconos de línea grises; la herramienta activa la marca un disco gris, no un color. Sin tonos por herramienta.
3. **El contenido manda**: la barra y los paneles no tapan la zona de escritura; nada de franjas fijas sobre la página.
4. **Una sola fuente de estado**: los controles nuevos llaman a lo que ya llama la barra (`Editor`), no duplican herramientas.

## 2. Tokens

### 2.1 Color (`ui/theme/Palette.kt`)
Se generan desde un esquema Material 3 sembrado con el color de acento (14 preajustes, «Cobalto» por defecto, o colores del sistema). Tres apariencias: Claro, Oscuro, Negro puro (`oled`), más «Sistema».

| Token | Uso | Claro | Oscuro |
|---|---|---|---|
| `desk` | fondo detrás de páginas e Inicio | `surface` | `surfaceContainerLowest` |
| `panel` | barras, laterales | `surfaceContainerLowest` | `surface` |
| `paper` | la hoja | `surfaceContainerLowest` | `surfaceContainerLow` |
| `surface` / `surfaceHi` | bloques / disco de herramienta activa | `…Lowest` / `…High` | `…High` / `…Highest` |
| `menuBg` | menús, popups, 2.ª barra | `…Lowest` | `…Low` |
| `border` | filetes de 1 dp | mezcla de `outlineVariant` | mezcla de `outlineVariant` |
| `text` / `textDim` | texto e iconos activos / secundarios e iconos en reposo | `onSurface` / `onSurfaceVariant` | igual |
| `accent` | selección, acciones primarias, FAB | `primary` | `primary` (sobre `primaryContainer` al seleccionar) |
| `danger` | borrar, vaciar | `error` | `error` |
| `disabled` | inactivo | `onSurface` 38 % | igual |

**Regla**: ningún color literal en UI salvo tinta del usuario, láser (`#FF3B30`) y nota adhesiva (`STICKY_FILL`/`STICKY_INK`).

### 2.2 Forma (`ui/theme/Shape.kt`)
Roles Material escalados por el estilo de esquina (Afiladas ×0,35, Redondeadas ×1, Suaves ×1,75):
`extraSmall` 4 · `small` 8 (controles) · `medium` 12 (tarjetas) · `large` 16 (menús, paneles, diálogos).
Hallazgo: 34 `RoundedCornerShape(n.dp)` literales (sobre todo 3 dp) no siguen el estilo. **Regla**: usar `MaterialTheme.shapes`.

### 2.3 Tipografía
No hay escala propia: tamaños literales en sp. Uso real: 12 sp (86), 13 (61), 14 (59), 15 (21), 11 (16), 16–20 (títulos).
**Regla** (escala a la que converger al tocar cada pantalla, sin barrido masivo):

| Rol | Tamaño | Peso |
|---|---|---|
| Título de pantalla | 20 sp | SemiBold |
| Título de diálogo/tarjeta | 16 sp | Medium |
| Cuerpo / fila | 14 sp | Normal |
| Secundario | 13 sp | Normal, `textDim` |
| Etiqueta / pie | 12 sp | Normal, `textDim` |
| Mínimo (badges) | 11 sp | — |

### 2.4 Espaciado y tamaños
- Rejilla de 4 dp (4, 8, 12, 16, 24).
- Barra (`BarMetrics`, `ui/ToolbarFrame.kt`): botón 36/42/50 dp, disco 30/34/40, icono 20/22/26, muestra de color 24/28/34 según Compacta/Normal/Cómoda.
- **Objetivo táctil**: 48 dp mínimo. Hoy solo «Cómoda» (50) lo cumple; Normal (42) y Compacta (36) no (TD-09). **Regla**: los controles nuevos fuera de la barra miden ≥ 48 dp.

### 2.5 Iconos
- `ui/icons/XnotesIcons.kt`: ~150 vectores en Compose, estilo de línea, 24 dp, trazo 2.
- Bolígrafos: 6 `res/drawable/ic_stroke_*.xml` (AN1-04) con la punta teñida del color de la tinta.
- **Regla**: icono de línea, sin relleno salvo estado; sin marcas de terceros; cada botón con `contentDescription` y tooltip.

## 3. Componentes
| Componente | Archivo | Uso |
|---|---|---|
| `ToolbarIcon` | `ui/Toolbar.kt` | botón de barra; `active` → disco `surfaceHi`, `selected` para TalkBack |
| `Island` + `Separator` | `ui/Toolbar.kt` | grupos de la barra separados por filetes |
| `PenBar` / `CanvasPenBar` | `ui/PenBar.kt` | 2.ª barra: tipos de trazo, grosores, colores, «+»; con el lazo, «Lazo libre» / «Rectángulo» |
| `WidthPresets`, `Swatch`, `ColorSwitcherPopup` | `ui/PenTypes.kt`, `ui/Toolbar.kt` | grosor y color |
| `SheetDialog`, `DialogField`, `DialogButtons`, `ConfirmButtons` | `ui/Dialogs.kt` | diálogos (320 dp), confirmación destructiva con `ButtonKind.DESTROY` |
| `MenuCard`, `MenuRow`, `MenuSwitch`, `MenuSlider`, `MenuSegmented` | `ui/Popups.kt` | menús y popups de herramienta |
| `PanelCard`, `PanelSwitch`, `PanelSegmented`, `PanelSlider` | `ui/SettingsPanel.kt` | paneles laterales de ajustes de nota/lienzo |
| `PrefCard`, `PrefIndex`, `SubTitle`, `FieldLabel` | `ui/PreferencesPane.kt` | Preferencias con índice |
| `GridFileTile`, `FolderChipTile`, `QuickTile`, `EntryMenu` | `ui/ExplorerTiles.kt`, `ui/Backstage.kt` | biblioteca |
| `Tooltip` | `ui/Tooltip.kt` | nombre al pasar el lápiz |
| `EmptyIllustration`, `EmptyHint` | `ui/EmptyArt.kt` | estados vacíos |

## 4. Mapa de pantallas y estados
| Pantalla | Archivo | Estados capturados | Notas |
|---|---|---|---|
| Inicio / explorador | `ui/Backstage.kt`, `Explorer*.kt` | cuadrícula, lista (tabla), búsqueda, claro/oscuro | 5 vistas: cuadrícula, galería, lista, columnas, línea temporal |
| Menú «nuevo» (FAB) | `ui/Backstage.kt` | abierto | Nota, Lienzo, Importar PDF, Carpeta |
| Nueva nota (plantillas) | `ui/NewNoteScreen.kt`, `TemplatePicker.kt` | — | nombres de plantilla en inglés (pendiente) |
| Papelera | `ui/TrashPane.kt` | con 3 elementos | borrado a 30 días, restaurar |
| Preferencias | `ui/PreferencesPane.kt` | Apariencia | 7 grupos con índice lateral |
| Acerca de | `ui/AboutPane.kt` | — | crédito a XNotes, MIT |
| Editor de notas (paginado) | `EditorActivity.kt`, `ui/Editor.kt`, `ui/Toolbar.kt` | barra, 2.ª barra con boli, miniaturas, oscuro | nota adhesiva, láser |
| Editor de lienzo (infinito) | `ui/InfiniteEditor.kt`, `ui/InfiniteToolbar.kt` | claro/oscuro, minimapa | **otra barra**: colores y grosores en línea, sin 2.ª barra, sin nota adhesiva ni láser |
| Diálogos / menús de herramienta | `ui/Dialogs.kt`, `ui/Popups.kt` | — | — |

## 5. Hallazgos que guían las siguientes tareas
1. **Dos barras distintas**: la de notas (v2, AN1-06) y la del lienzo (heredada). **Hecho (AN2-04)**: el lienzo usa la misma 2.ª barra (`CanvasPenBar`), colores ocultos por defecto en la principal y láser. La nota adhesiva espera a que el lienzo tenga cuadros de texto (AN5-03). Una barra guardada antes conserva sus colores y la 2.ª barra muestra solo los tipos de trazo.
2. **Botones por debajo de 48 dp** en la barra Normal/Compacta (TD-09) → AN2-06.
3. **Tipografía y esquinas literales** → converger con las reglas 2.2/2.3 en cada pantalla que se toque.
4. **Biblioteca**: carpetas de primer nivel en el lateral (hecho); faltan subcarpetas desplegables y recientes reales → AN2-02.
5. Nota adhesiva antigua con texto claro en oscuro (dato de antes del arreglo) → limitación conocida.
