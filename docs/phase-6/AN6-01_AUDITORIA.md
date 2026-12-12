# AN6-01 · Auditoría PDF y exportadores (2026-12-12)

Lectura del código en `main` @ `c556eb9` (con los cambios locales sin commit del 2026-12-12). Sin cambios de código.

## 1. Bibliotecas (no duplicar)

| Biblioteca | Uso | Licencia | Dónde |
|---|---|---|---|
| PDFium (vendorizado, C++) | Abrir y renderizar PDF, texto, enlaces, errores (`PdfOpenError`: FILE, FORMAT, PASSWORD, SECURITY) | BSD-3 | `app/src/main/cpp/pdfium`, `pdf_jni.cpp`, `platform/Pdfium*.kt` |
| pdfbox-android 2.0.27.0 | Escribir PDF vectorial (exportación), unir PDF, marcadores, etiquetas | Apache 2.0 | `platform/PdfBoxRenderer.kt`, `PdfJoin.kt`, `PdfBookmarks.kt`, `PdfTags.kt` |
| androidsvg 1.4 | Leer SVG importados | Apache 2.0 | `format/SvgReader.kt`, `platform/VectorScenes.kt` |
| commonmark 0.30.1 | Parsear Markdown del texto de flujo (entrada, no salida) | BSD-2 | `core/text/MarkdownParser.kt` |

Conclusión: PDFium lee y PdfBox escribe. No hace falta `PdfRenderer` ni ninguna dependencia nueva para la fase 6.

## 2. Lo que ya existe

| Capacidad | Estado | Código |
|---|---|---|
| Importar PDF como nota paginada | Hecho. Cada `Page` apunta a una página del PDF (`pdfPage`); el original no se toca | `core/model/Page.kt`, `ImportDialogs` (biblioteca) |
| Unir un segundo PDF a una nota | Hecho, añade al final sin mover índices | `platform/PdfJoin.kt` |
| Anotaciones y markups sobre PDF | Hecho, con import/export XFDF | `core/pdf/Markups.kt`, `format/MarkupsXfdf.kt` |
| Texto, enlaces, índice, búsqueda en PDF | Hecho | `core/pdf/*`, `platform/PdfText.kt`, `PdfOutline.kt` |
| Exportar nota a PDF vectorial | Hecho: tinta y figuras como trazados, página PDF original sin rasterizar; solo el neón se rasteriza (`PdfItemRaster`) | `platform/PdfExports.kt`, `PdfBoxRenderer.kt` |
| Exportar pizarra infinita a PDF | Hecho: una página recortada al contenido + margen (no el espacio infinito) | `platform/CanvasPdf.kt`, `core/infinite/CanvasPdfLayout.kt` |
| PDF editable (`.xnote` dentro del PDF) | Hecho: el PDF lleva la nota como adjunto y se reabre editable | `format/XnotesPdf.kt` |
| Exportación por lotes / carpetas | Hecho: ZIP que conserva el árbol de carpetas, cancelable | `platform/PdfBatch.kt`, `core/util/ExportZip.kt` |
| Exportación fuera del hilo UI y cancelable | Hecho: servicio en primer plano, `CancellableOutputStream` | `PdfExportService.kt`, `PdfBatch.kt` |
| PNG | Parcial: página completa (`pageImagePng`) y captura de región como imagen; sin diálogo de escala ni transparencia | `ui/Editor.kt`, `platform/ShareFiles.kt` |
| Recortar imágenes | Hecho para imágenes (JPEG/PNG/WebP/SVG), no para PDF | `platform/ImageCropper.kt` |

Tests existentes: `XnotesPdfTest` (25), `PdfNoteTest` (11), `PdfBatchTest` (9), `PdfiumThreadTest` (8), `PdfExportStoreTest` (6), `PdfExporterPaperTest` (3), `PdfExporterSourceTest` (1), `NoteSurvivalTest`, `FormatGateTest`, fixture `golden-note-v1.xnote`.

## 3. Lo que falta, por tarea del plan

| ID | Hueco | ¿Toca zona protegida? |
|---|---|---|
| AN6-02 Páginas PDF como objetos | El lienzo infinito no admite PDF: no hay ningún tipo de elemento "página PDF" en `core/infinite` ni en el formato del lienzo | Sí: `core/infinite`, `format/CanvasCodec.kt`, persistencia |
| AN6-03 Visor PDF integrado | La nota paginada ya es un visor con anotaciones. Falta un visor dentro de la pizarra | Depende del diseño; probablemente `canvas/` |
| AN6-04 Pantalla dividida y recortes | No hay vista dividida PDF + lienzo dentro de la app (solo la multiventana de Android). Recorte de PDF: no existe | UI no protegida; el recorte como objeto sí toca formato |
| AN6-05 Exportadores | PDF: falta región y paginado A4/A3 de la pizarra. PNG: falta diálogo (región, escala, transparencia, tiles). JPEG, SVG y Markdown: no existen | No en principio (`platform/` y `ui/`) |
| AN6-06 Archivo editable y backup | Sin `docs/FORMAT.md`. `.atlasnotes` no existe. Backup de carpetas: solo como ZIP de PDF, no de `.xnote` | Sí si cambia el contenedor (`format/`) |
| AN6-07 Seguridad y gate | PDF cifrado ya da error tipado; falta comprobar mensaje en UI, PDF grandes/corruptos e importación cancelada | No |

## 4. Propuesta de orden

1. **AN6-05 sin tocar zonas protegidas**: exportar pizarra/nota a PNG y JPEG con región y escala, y PDF paginado de la pizarra, reutilizando `renderRegionBitmap`, `CanvasPdfLayout` y `PdfBoxRenderer`. Es funcionalidad nueva: necesita el OK del propietario.
2. **AN6-07 parcial**: tests de PDF corrupto, cifrado y cancelado con lo que ya hay.
3. **`docs/FORMAT.md`** a partir del `.xnote` real (requisito de §9.3 antes de decidir `.atlasnotes`).
4. AN6-02/03/04 y `.atlasnotes` solo tras propuesta aprobada, porque tocan `core/infinite` y `format/`.
