# Formato de archivo de AtlasNotes

Descripción del formato tal como lo escribe y lee el código (`format/DocumentCodec.kt`, `format/CanvasCodec.kt`) en `main` @ `e5054ff`. Si este documento y el código discrepan, manda el código; corregir aquí.

## 1. Tipos de archivo

| Extensión | Contenido | Escribe | Lee |
|---|---|---|---|
| `.atlas` | Nota paginada | sí | sí |
| `.xnote` | Nota paginada de XNotes (mismo contenedor) | no | sí |
| `.atlascanvas` | Pizarra infinita | sí | sí |
| `.xcanvas` | Pizarra de XNotes (mismo contenedor) | no | sí |
| `.pdf` | PDF; si se ha escrito encima, lleva la nota dentro (§7) | sí | sí |

La extensión solo decide el tipo (`core/util/DocumentKind.kt`). El contenido de `.atlas` y `.xnote` es idéntico, igual que el de `.atlascanvas` y `.xcanvas`: renombrar basta para pasar de uno a otro.

## 2. Contenedor

Un ZIP normal. Los lectores buscan cada entrada por su nombre; el orden no significa nada.

| Entrada | Método | Contenido | Dónde |
|---|---|---|---|
| `manifest.json` | DEFLATED (nivel 1) | Todo el documento menos los binarios | nota y pizarra |
| `assets/image-NNN.png` / `.svg` | STORED | Imágenes insertadas, numeradas desde 000 | nota y pizarra |
| `assets/audio-NNN.<ext>` | STORED | Grabaciones (`ext` de 1 a 5 caracteres `[a-z0-9]`, si no `m4a`) | nota y pizarra |
| `assets/template-<clave>.xtemplate` | STORED | Plantillas empaquetadas que usa la nota | nota |
| `assets/source.pdf` | STORED | PDF original importado, sin modificar | nota |
| `flow.xml` | DEFLATED | Texto de flujo (ODF), solo si no está vacío | nota |
| `templates/<clave>.xtemplate` | DEFLATED | Plantillas de texto que usa la nota | nota |
| `markups.xfdf` | DEFLATED | Subrayados y marcas de texto sobre PDF (XFDF), solo si hay | nota |

Los binarios van primero y el manifest al final. Así un guardado posterior puede reescribir solo la cola (`format/ZipTail.kt`) sin mover el PDF ni las imágenes. `<clave>` cumple `[A-Za-z0-9._-]{1,64}`.

## 3. Manifest de una nota (`format: "xnote"`)

```json
{
  "format": "xnote", "version": 1, "writer": 67,
  "created": "2026-12-12T10:00:00Z", "dpi": 150, "has_pdf": false,
  "bookmarks": [{ "page": 0, "label": "Tema 1" }],
  "pages": [{
    "width": 1240.0, "height": 1754.0, "pdf_page": null,
    "items": [ ... ], "style": { ... }, "margins": { ... }, "rooms": [ ... ]
  }],
  "style": { ... }, "margins": { ... }, "new_page_size": { ... }
}
```

- `format`: obligatorio. Si no es `"xnote"` el archivo se rechaza.
- `version`: 1. Se escribe pero hoy no se comprueba al leer.
- `writer`: versión de la app que lo escribió. Fecha las convenciones: tinta anterior a 43 se simplifica al abrir; páginas anteriores a 67 copian los ajustes de plantilla.
- `pdf_page`: índice de página del `assets/source.pdf` que hay debajo, o `null`. `pdf_turn`, `cover`: opcionales.
- `style`, `margins`, `rooms`, `new_page_size`: solo se escriben si tienen algo.

## 4. Manifest de una pizarra (`format: "xcanvas"`)

```json
{
  "format": "xcanvas", "version": 1, "writer": 47,
  "created": "...", "dpi": 150,
  "background": { "pattern": "...", "pattern_color": [r,g,b,a], "spacing": 0.0, "paper_color": [r,g,b,a] },
  "view": { "cx": 0.0, "cy": 0.0, "zoom": 1.0 },
  "waypoints": [{ "name": "...", "cx": 0.0, "cy": 0.0, "zoom": 1.0 }],
  "items": [ ... ]
}
```

Un solo plano sin páginas. `background` va completo (no hay nivel superior del que heredar). `view` y `waypoints` solo si existen.

## 5. Elementos (`items`)

Cada elemento lleva `kind`. Comunes y opcionales: `locked: true`, `group: <int>`, `id: <int>` (solo si un conector se engancha a él), `rec`/`rec_ms` (sincronía con una grabación).

| `kind` | Campos principales |
|---|---|
| `stroke` | `tool` (id de `Tool`), `config` (`base_width`, `pressure_enabled`, `pressure_min_factor`, `direction_strength`, `rgba` y opcionales de velocidad, afilado, neón, discontinuo, subrayador, opacidad), `samples`, `speed_scale`, `smooth_scale`, `straight`, `cuts` |
| `image` | `asset` (nombre de entrada), `rect` [x,y,w,h], `src_w`, `src_h`, `orientation`, `angle`, `flip`, `part` (recorte) |
| `audio` | `asset`, `rect`, `rid`, `name`, `duration_ms`, `peaks` (Base64) |
| `text` | `pos`, `width`, `text`, `rgba`, `point_size`, `font_face`, `auto_color`, `auto_width`, `flow` (ODF si es texto con formato), `box_*`. Solo en notas |
| `shape` | `shape`, `start`, `end`, `stroke_rgba`, `stroke_width`, `fill_rgba`, `points`, y si hace falta `geom`/`flip_geom`, `rect`, `angle`, `path` (SVG), `n`, `adj`, `head_start`/`head_end`, neón, discontinuo, `label` |
| `shape` + `connector` | Un conector se escribe como polilínea (`shape` = polyline) para lectores antiguos, más el objeto `connector`: `routing`, `from`/`to` (`at`, y `item` + `point` si está enganchado), `axis` + `coords` o `waypoints` |
| `glyphs`, `fill` | Figuras propias (texto dibujado, relleno de área) con los campos de `shape`; los lectores antiguos las saltan |
| `tape` | `mode`, `points`, `width`, `rgba`, `pattern` |

**Muestras de tinta:** cada una es `[x, y, presión]`; el bolígrafo de velocidad añade `t` (ms) y factor de anchura: `[x, y, p, t, w]`. `x`, `y` se redondean a 0,01 px y la presión a 0,001.

## 6. Unidades, coordenadas y orden

- Coordenadas en píxeles de contenido a `dpi` puntos por pulgada (150 por defecto). Origen arriba a la izquierda, `y` hacia abajo. En una nota, relativas a su página; en una pizarra, al plano infinito.
- Colores: `[r, g, b, a]`, enteros 0–255.
- Orden de dibujo: el del array `items`; el primero queda debajo. Las imágenes y grabaciones se vuelven a colocar en su posición tras leer sus binarios.
- Las referencias a binarios son por nombre de entrada (`asset`).

## 7. PDF editable

Al exportar una nota a PDF «editable», el PDF lleva la nota completa como adjunto (clave `XNotes`, `format/XnotesPdf.kt`) y una cola `%xnotes-tail` que la localiza. AtlasNotes lo reabre como nota; cualquier otro lector ve solo el PDF.

## 8. Compatibilidad y robustez

- **Campos desconocidos:** se ignoran (`skipValue`). **Tipos de elemento desconocidos:** se saltan. **Entradas desconocidas:** se saltan sin cargarlas en memoria. Campos que faltan: valor por defecto del modelo.
- Lo nuevo se escribe solo cuando tiene valor, para que un documento sencillo sea idéntico byte a byte al de versiones anteriores.
- Figuras que un lector antiguo no sabe dibujar llevan una silueta poligonal equivalente; la geometría real va en claves que el lector antiguo salta.
- Límites al leer: `markups.xfdf` ≤ 32 MiB; plantilla de texto ≤ 1 MiB; plantilla empaquetada ≤ 16 MiB; márgenes en 0–1; tamaño de página personalizado acotado; JSON mal formado = archivo rechazado.
- PDF e imágenes se copian a archivos temporales en streaming; nunca se leen enteros en memoria.
- El parser no ejecuta código. Las entradas se leen por nombre fijo, no se extraen a rutas del ZIP, así que no hay path traversal posible al abrir un documento.
- Migraciones: no hay pasos de migración explícitos; `writer` decide los ajustes de compatibilidad al leer (§3). Sin checksums propios más allá del CRC de cada entrada ZIP.

## 9. Copia de seguridad de carpetas (`.atlasnotes`)

Implementado en AN6-06 (`platform/FolderBackup.kt`, escritura con `platform/PdfBatch.kt` y `core/util/ExportZip.kt`).

- Es un ZIP. Primera entrada: `backup.json` = `{"format":"atlasnotes-backup","version":1,"created":"<ISO-8601>","entries":3}`. El campo `entries` cuenta las entradas posteriores, incluidas las carpetas. Si el total difiere, se rechaza la copia. Sin la primera entrada, o con otro `format` o una `version` mayor que la que entiende la app, el archivo no se acepta como copia.
- Después, las carpetas (entradas que terminan en `/`) y los documentos (`.atlas`, `.atlascanvas`, `.pdf` y los antiguos `.xnote`/`.xcanvas`) copiados byte a byte, STORED, con el árbol de carpetas elegido. Se requiere al menos un documento. Otros archivos de la biblioteca no se copian. Nombres repetidos entre hermanos se numeran: «x (2).atlas».
- La integridad de cada archivo la da el CRC32 de su entrada ZIP, que se comprueba al leer.
- Se crea desde la selección de la biblioteca («Copia de seguridad…») y se puede cancelar; cancelar o fallar borra el archivo de destino.

**Restaurar** («Nuevo» → «Restaurar copia de seguridad…») nunca sobrescribe:

1. Descomprime en una carpeta temporal propia de la app. Rechaza la copia entera si falta el índice, si hay rutas absolutas, con `..`, `\`, `:` o caracteres de control, nombres repetidos sin distinguir mayúsculas, rutas de más de 64 segmentos o 1024 caracteres, directorios con datos, más de 20 000 entradas, o más bytes descomprimidos que la mitad del espacio libre menos 64 MiB (se cuentan también los archivos omitidos al leer, con independencia del tamaño declarado).
2. Abre de prueba cada documento (manifest de nota o pizarra, cabecera `%PDF-`). Los ilegibles y los archivos que no son documentos se omiten y se cuentan.
3. Solo entonces crea una carpeta nueva «Restaurado AAAA-MM-DD» (numerada si existe) en la raíz de la biblioteca y copia dentro. Si se cancela o falla la escritura, se pide al proveedor que elimine únicamente la carpeta recién creada. Si el proveedor rechaza el borrado, puede quedar una carpeta incompleta.
