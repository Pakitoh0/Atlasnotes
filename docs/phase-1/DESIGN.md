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
