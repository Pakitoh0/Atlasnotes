# Diseño de fase 1

PENDIENTE (AN1-04 a AN1-06). Se rellenará con capturas antes/después, paleta, tamaños, estados, radios y espaciados. El acento y los bocetos requieren aprobación del propietario.

Punto de partida observado: tema propio `ui/theme/XnotesTheme.kt` + `Palette.kt` sobre Material 3, iconos de línea en `ui/icons/XnotesIcons.kt`, efecto cristal en `ui/glass/`.

## Icono de AtlasNotes (AN1-02, propuesta)

- Adaptativo: fondo `#1F4F96` (azul sobrio), primer plano blanco: una «A» de trazo redondeado (5,5 de 108) cuyo hueco ocupa un plumín con orificio y hendidura (`res/drawable/ic_launcher_foreground.xml`). La misma capa sirve de icono temático (monocromo).
- Sustituye en el selector al icono por defecto de XNotes («Bubblegum and violet»); los otros 7 alternativos y los 3 heredados se mantienen.
- Estado: PENDIENTE de aprobación del propietario.

## Barra y panel del bolígrafo (AN1-05, integrado 2026-12-03)

Decisión del propietario (ver `docs/memory/MEMORY.md`): un solo bolígrafo con tipos de trazo. Alternativas evaluadas por toques por acción en `an1-05-alternativas.png`; se integró una variante de B sin flecha (los tipos son la primera fila del panel que ya abre el boli armado: 2 toques, sin gesto nuevo).

| Elemento | Decisión |
|---|---|
| Escritura en la barra | Bolígrafo · Subrayador · Borrador. El botón del boli muestra el tipo en mano (o el último usado) |
| Tipos de trazo | Continuo, Discontinuo, Punteado, Caligrafía, Velocidad, Afilado: pastillas icono + nombre, 2 por fila, 44 dp de alto, `Role.RadioButton` + `selected` |
| Punteado | `Tool.DASHED` con `dashLength` 0,5 y hueco 7 (los extremos redondos dibujan puntos); el deslizador de longitud se oculta |
| Color del boli | La silueta del boli y del subrayador se rellena con su tinta (color fijado o color activo); el contorno de línea va encima |
| Grosores | Fino ×0,6 · Medio ×1 · Grueso ×2 del grosor original de cada herramienta, junto a los colores; siempre visibles (la barra no cambia de largo), desactivados sin herramienta con grosor |
| Grupos | Cada sección en una «isla» `surfaceHi` con esquinas de 8 dp (el propietario descartó las pastillas redondas), sin rayas |
| Herramienta activa | Relleno + anillo de 2 dp separado 2 dp (`accent`): se distingue por forma, no solo por color |

Capturas en la tablet: `an1-05-barras.png` (claro y oscuro), `an1-05-panel.png`.

## Preferencias y biblioteca (AN1-06, integrado 2026-12-03, en revisión)

Opción A elegida por el propietario: una sola página con índice lateral (solo con ancho ≥ 720 dp) y una tarjeta por grupo.

| Grupo | Contenido |
|---|---|
| Apariencia | Tema, modo de color, paletas, estilo, esquinas, cristal |
| Idioma y pantalla | Idioma, pantalla completa, pestañas, pantalla encendida |
| Lápiz y gestos | Dedo, desplazamiento, formas, botones del lápiz, toques |
| Notas y páginas | Plantilla de nombre, tamaño, orientación, márgenes, color de página |
| Inicio y explorador | Sin cambios de contenido |
| Barra de herramientas | Pestañas «Nota» / «Lienzo» en lugar de «xnote» / «xcanvas» |
| Copia de seguridad | Exportar / importar |

Retirado por decisión del propietario (app para usuarios normales): «Texto y código» (fuentes, resaltado de código, marcadores PDF) y «Rendimiento» (caché, memoria de pestañas, búfer frontal). Los valores guardados siguen aplicándose; solo no se muestran.

Usabilidad: «Restablecer valores predeterminados» pide confirmación; las etiquetas de campo van en color de texto (el acento parecía un enlace); «OLED» → «Negro puro»; la plantilla con códigos YYYY/MM solo aparece al elegir «Personalizado»; «Mostrar menú de depuración» solo se ofrece si ya estaba asignado; el índice usa `Role.Tab` + seleccionado y fondo, no solo color.

Biblioteca: la tarjeta de la cuadrícula es entera (miniatura + nombre en negrita) con borde y esquinas del tema; los chips de orden, agrupación y cronología solo se rellenan cuando difieren del valor por defecto.

Capturas: `an1-06-bocetos.png`, `an1-06-pantallas.png`. Pendiente: vertical, pantalla dividida, texto grande y TalkBack completo.

## Barra v2 (AN1-06, 2026-12-03, a partir de las referencias del propietario)

- **Minimalista** (decisión del propietario): iconos en gris, sin color por herramienta, sin paneles detrás de los grupos; un separador fino entre grupos; la herramienta activa sobre un disco gris suave (`surfaceHi`), sin anillo de acento. Se probaron tonos por herramienta y se descartaron.
- **Barra por defecto de notas**: Inicio · Panel lateral · Lazo, Bolígrafo, Subrayador, Borrador · Texto, Forma, Nota adhesiva, Puntero láser (y Marcado si hay PDF) · Deshacer, Rehacer · Buscar · ajustes. Ocultas pero disponibles en Preferencias → Barra: Desplazar, Seleccionar, Insertar espacio, Captura, Varita, Cinta, Regla, Cuadro de texto, Imagen (incluye audio y fotos) y Colores. Lienzos: sin cambios salvo las variantes del boli.
- **Segunda barra** (`ui/PenBar.kt`): con un boli en la mano muestra los 6 tipos de trazo, 3 grosores, los colores y «+» (añade un color a la barra); con el subrayador, grosores y colores; con el borrador, grosores. Va bajo la barra (o sobre ella si está abajo). Solo en notas.
- **Nota adhesiva**: arma el cuadro de texto con fondo amarillo para los cuadros nuevos; los valores guardados del cuadro de texto no cambian.
- **Puntero láser**: capa de la interfaz sobre la página; rastro rojo que se apaga en 1 s y no se guarda. Mientras está activo, los dedos también dibujan el rastro (no desplazan). Atrás lo apaga. Solo en notas.
- **Formato de texto**: la franja inferior de formato (`TextFormatBar`) se ha eliminado a petición del propietario; queda la barra flotante de fuente y tamaño del cuadro.
- Código protegido: `core/tools/ToolbarLayout.kt` recibe `STICKY_NOTE`, `LASER` y `NOTE_HIDDEN_BY_DEFAULT` (aprobado por el propietario el 2026-12-03; excepción en `ci/policy.json`). Las barras guardadas reciben los dos botones nuevos tras «Forma».

Capturas e ideas: `an1-05-ideas-barra.png`. Pendiente: modo oscuro de la segunda barra, barra a la izquierda/derecha y flotante, S Pen real.
