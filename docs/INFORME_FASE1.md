# Informe de la fase 1 — AtlasNotes 0.1.0

Fecha: 2026-12-03 · Rama `main` @ `e7c034a` (en GitHub) · Tablet de pruebas: Galaxy Tab S10 Lite (SM-X400), Android 16

## Resumen

| Tarea | Estado |
|---|---|
| AN1-01 Auditoría, compilación y baseline | Hecha · falta S Pen real |
| AN1-02 Fork, identidad, instalación independiente | Hecha · falta S Pen real y aprobar el icono |
| AN1-03 Español / inglés y selector de idioma | Hecha · falta tu revisión de textos y texto grande |
| AN1-04 Iconos de bolígrafos y panel | Hecha · falta S Pen real |
| AN1-05 Barra y editor | Hecha (`330789b`) · falta S Pen real |
| AN1-06 Biblioteca, ajustes, tema, accesibilidad | Hecha (`e7c034a`) · faltan pruebas físicas sueltas |
| AN1-07 CI, validación física y APK 0.1.0 | En curso: CI montada; faltan validación física y APK candidato |

## Lo que se ha hecho

### CI (commits `90f8009`, `6244c23`)
- GitHub Actions con guardián de alcance (bloquea cambios en código protegido sin excepción aprobada), control ES/EN, lint con baseline (377 errores heredados congelados), tests JVM con mínimo y APK debug.
- `scripts/ci/preflight.sh` repite en local lo mismo que la CI. Último preflight: **verde, 2 775 tests**.
- Runs en GitHub: AN1-04 y AN1-05 en verde; el de AN1-06 (`47150545359`) estaba en marcha al escribir esto.

### AN1-04 — Iconos de bolígrafo (`de0cecb`, `986d00c`)
- Iconos propios en estilo de línea para cada boli, generados por `tools/icons/gen_pen_icons.py`.
- La barra anuncia a TalkBack qué herramienta está activa.

### AN1-05 — Barra y editor (`330789b`)
- Un solo botón de bolígrafo; Continuo, Discontinuo, Punteado, Caligrafía, Velocidad y Afilado se eligen dentro.
- El icono del boli se tiñe con el color de la tinta; tres grosores rápidos (fino, medio, grueso).

### AN1-06 — Preferencias, biblioteca y barra v2 (`e7c034a`)
- **Preferencias**: una sola página con índice lateral y tarjetas (Apariencia, Idioma y pantalla, Lápiz y gestos, Notas y páginas, Inicio y explorador, Barra de herramientas, Copia de seguridad).
  - Quitadas, por ser una app para usuarios normales: «Texto y código» y «Rendimiento» (sus valores siguen aplicándose).
  - Usabilidad: restablecer pide confirmación; etiquetas que ya no parecen enlaces; «OLED» → «Negro puro»; la plantilla de nombre con códigos solo aparece en «Personalizado»; el menú de depuración no se ofrece.
- **Biblioteca**: tarjetas enteras en la cuadrícula; los filtros solo se rellenan cuando cambian.
- **Barra minimalista** (como tu referencia): iconos grises, separadores finos, herramienta activa con disco gris.
  - Por defecto en notas: Lazo, Boli, Subrayador, Borrador · Texto, Forma, Nota adhesiva, Puntero láser · Deshacer, Rehacer · Buscar. Lo demás (regla, imagen, cinta…) queda oculto y se recupera en Preferencias.
- **Segunda barra** al coger el boli: tipos de trazo, grosores, colores y «+». Con subrayador, grosores y colores; con borrador, grosores.
- **Nota adhesiva**: cuadro de texto amarillo con tinta oscura.
- **Puntero láser**: rastro rojo que se apaga en 1 s y no se guarda; solo el lápiz apunta, el dedo desplaza, la palma se descarta.
- **Eliminada** la franja inferior de formato de texto.
- Código protegido tocado con tu aprobación: `core/tools/ToolbarLayout.kt` (dos botones nuevos y visibilidad por defecto), con excepción en `ci/policy.json`.

### Pruebas a fondo en la tablet
- 7 fallos encontrados y arreglados: láser (punto que se apagaba quieto, palma que pintaba, dedo que no desplazaba, barra flotante inaccesible, nombre duplicado para TalkBack), notas adhesivas ilegibles en oscuro, segunda barra cortada en vertical, Preferencias congelada al abrir.
- Estrés con `monkey`: 7 500 eventos aleatorios, **0 cierres, 0 bloqueos**.

| Rendimiento | Debug | Release (R8) |
|---|---|---|
| Arranque en frío | ~1,9 s (igual que la referencia) | ~0,72 s |
| Memoria en reposo | ~175 MB | ~78 MB |
| Abrir Preferencias (peor fotograma) | ~250 ms (antes ~500) | ~50 ms (143 la 1.ª vez) |
| Escribir con el lápiz | ningún fotograma > 16 ms | — |

Detalle en `docs/phase-1/TEST_REPORT.md`; decisiones de diseño en `docs/phase-1/DESIGN.md`.

## Lo que falta

### Lo tienes que hacer tú (necesita tu mano o tu decisión)
- [ ] **Pruebas con el S Pen real**: presión, palma real, botón lateral, latencia; ver la diferencia entre Caligrafía, Velocidad y Afilado; el láser con el lápiz de verdad.
- [ ] **Revisar los textos** en español e inglés (AN1-03) y **aprobar el icono** de la app (AN1-02).
- [ ] **Desbloquear la tablet** para terminar: se bloqueó al final de la sesión.
- [ ] Revisar si quedó algún garabato en la **nota de pantalla apagada de Samsung** (el lápiz simulado pudo caer ahí cuando se apagó la pantalla).
- [ ] Decidir si borro los **datos de prueba**: nota `untitled_2` y carpeta vacía «nueva».

### Lo hago yo (AN1-07 y restos)
- [ ] Restablecer Preferencias en la tablet (monkey cambió el color de acento a morado).
- [ ] Comprobar el desplazamiento de la segunda barra en vertical, la barra a los lados y flotante, pantalla dividida y texto grande.
- [ ] Recorrido completo con **TalkBack**.
- [ ] Validación física de G5/G6 y **APK candidato 0.1.0** (`candidate.yml`); la firma de publicación la haces tú.
- [ ] CI: `actionlint` y protección de la rama `main`.
- [ ] Comprobar que el run de CI de `e7c034a` termina en verde.

### Limitaciones conocidas (decidir si se arreglan)
- Segunda barra, nota adhesiva y láser solo en **notas**, no en lienzos.
- Al ocultar «Imagen» por defecto también queda oculto su menú de **audio y fotos**.
- Las notas adhesivas creadas antes del arreglo siguen con texto blanco en modo oscuro.
- El botón del boli se anuncia con el tipo armado («Discontinuo») en vez de «Bolígrafo».
- La persistencia del último tipo de trazo no existe: tras reiniciar vuelve a «Continuo» (cambiarlo toca el esquema de ajustes).
- Nombres de plantillas de la pantalla «Nota nueva» en inglés.
- Deuda técnica abierta: TD-02 (`Editor.kt` de 11 k líneas), TD-06 (`NewApi`), TD-07 (sin selector de idioma en Android 8–12), TD-08 (decimales con punto), TD-09 (botones de 36/42 dp, por debajo de 48 dp). Ver `docs/TECHNICAL_DEBT.md`.
