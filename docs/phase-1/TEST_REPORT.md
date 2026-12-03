# Informe de pruebas de fase 1

Matriz de aceptación: `plan.md` §8.2. Toda prueba física no realizada figura como `PENDIENTE`, nunca como `PASS`.

## AN1-02 (2026-12-03, rama `atlasnotes/phase-1`, sin commit)

| Prueba | Resultado |
|---|---|
| `:app:assembleDebug` | PASS (52 s, incremental) |
| `:app:testDebugUnitTest` | PASS: 2 768 tests, 0 fallos |
| `:app:lintDebug` | Igual que la baseline: 377 errores / 227 avisos / 67 sugerencias; **0 nuevos** |
| Instalación paralela | PASS: `local.atlasnotes.app.debug` y `com.xnotes.debug` instaladas a la vez en el usuario 0 |
| Aislamiento de datos | PASS: AtlasNotes arranca sin carpeta elegida; cada app ve solo su `/sdcard/Android/data/<pkg>/files/Notes/` |
| Crear lienzo y reabrir tras forzar cierre | PASS (lienzo vacío `atlas_g2.xcanvas`) |
| «Acerca de», título e icono | PASS visual (capturas en la sesión); icono pendiente de aprobación del propietario |
| Escribir, guardar y reabrir con trazos | PENDIENTE (S Pen) |

## AN1-03 (2026-12-03, rama `atlasnotes/phase-1`, sin commit)

| Prueba | Resultado |
|---|---|
| Paridad de claves, placeholders, plurales, arrays y apóstrofos (`tools/i18n/check_translation.py`) | PASS: 1 135/1 135, 0 problemas. El validador detecta errores inyectados (clave ausente, placeholder cambiado, plural sin `one`, apóstrofo sin escapar) |
| `:app:assembleDebug` | PASS |
| `:app:testDebugUnitTest` | PASS: 2 768 tests, 0 fallos |
| `:app:lintDebug` | Igual que la baseline: 377 / 227 / 67; ningún aviso en `values-es` |
| Idioma del sistema (es-ES) sin elección en la app | PASS: interfaz en español |
| Selector → English | PASS: cambia al momento, recrea la Activity en el mismo proceso, sin bucle ni crash; vuelve a Inicio (no se queda en Preferencias) |
| Selector → Español, forzar cierre y reabrir | PASS: se conserva (`cmd locale get-app-locales` = `[es]`) |
| Panel del bolígrafo y Preferencias en español | PASS visual: sin textos cortados en horizontal |
| Cambio de idioma con una nota con trazos abierta | PENDIENTE (S Pen); el guardado lo cubre el `onPause` existente |
| Texto grande, vertical, pantalla dividida | PENDIENTE |
| Android 8–12 (sin selector, sigue al sistema) | PENDIENTE: sin dispositivo |

Incidencia de la prueba: un toque automático durante una transición eligió el preset de color «Cobalto». No es un fallo de la app (abrir el lienzo no cambia el color); se restauró «Chicle».

## AN1-04 + accesibilidad de la barra (2026-12-03, `main` @ `6244c23` + cambio en `ui/Toolbar.kt`)

APK debug: 65 559 180 bytes, SHA-256 `429b24e75e2e629d5cb9f10550b0c5f15adeb5cbafe6d732274f941a1045b9d9`. Tablet SM-X400, horizontal 2112×1320, batería 72 %, 23 °C, cargando por USB. Instalado con `install -r` sobre la versión anterior: datos conservados.

| Prueba | Resultado |
|---|---|
| Preflight (`scripts/ci/preflight.sh`) | PASS: controles 14/14, scope, ES/EN, lint 0 nuevos, 2 768 tests, APK |
| GitHub Actions run 47104316822 (`6244c23`) | PASS (scope, resources, android, quality-gate) |
| Iconos de bolígrafo en la barra del lienzo, claro y oscuro | PASS visual (capturas en `build/tablet/`, fuera de git) |
| Cada icono arma su herramienta | PASS con `input stylus`: Discontinuo (guiones), Caligrafía, Velocidad, Afilado, Subrayador (banda translúcida). Bolígrafo: trazo uniforme |
| Herramienta activa anunciada por accesibilidad | PASS: el botón armado expone `checked=true` (Compose traduce `selected`), el resto `false`; deshacer/rehacer/inicio sin estado |
| Escribir, forzar cierre y reabrir | PASS: 2 trazos (`input stylus`), autosave 283 → 1 287 B, SHA-256 idéntico antes y después de `force-stop`, miniatura con los trazos |
| Deshacer | PASS: 5 deshacer quitan exactamente los 5 trazos de prueba |
| Arranque en frío (`am start -S -W`, 5×) | 1 837 / 1 839 / 1 870 / 1 878 / 1 880 ms; **mediana 1 870 ms** (baseline 1 890) |
| PSS en inicio (3 muestras) | **~170 MB** (169 454–171 841 KB; baseline ~174) |
| PSS en el lienzo tras paneo (3 muestras) | **~237 MB** (236 815–238 277 KB; baseline ~246) |
| Tamaño APK | +3,2 MB frente a XNotes (62,4 → 65,6 MB); objetivo < 5 MB cumplido. Debug sin R8: no se ha analizado de dónde sale |
| Coexistencia con XNotes | NO APLICABLE ahora: `com.xnotes.debug` ya no está instalada en el usuario 0 |
| Presión, palma, botón lateral y latencia del S Pen | PENDIENTE (propietario, S Pen real). `input stylus` no las sustituye |
| Botones de 48 dp | PARCIAL: 36/42/50 dp según el tamaño de barra elegido; solo «Cómoda» llega a 48 (TD-09) |

Nota: el dedo desplaza el lienzo y el lápiz escribe (comportamiento heredado de XNotes); por eso las pruebas usan `input stylus`.

## AN1-05 barra y panel (2026-12-03, sin commit)

| Prueba | Resultado |
|---|---|
| Preflight | PASS: controles 14/14, scope (excepción registrada para `ToolbarLayout.kt`), ES/EN 1 141/1 141, lint 0 nuevos, 2 769 tests (nuevo: los bolis ocultos no reaparecen al recargar el layout), APK |
| Primera versión | FAIL corregido: `HIDDEN_BY_DEFAULT` declarado tras `DEFAULT` → `ExceptionInInitializerError` en todos los tests del layout |
| Barra guardada en la tablet | No recoge el nuevo valor por defecto (esperado); aplicado con «Restablecer» en Preferencias → Barra (xnote y xcanvas), que coincidían con el valor por defecto anterior |
| Islas | FAIL corregido: con `surface` no se veían en claro; ahora `surfaceHi`. PASS visual en claro y oscuro |
| Color del boli | Primero solo la punta (casi invisible a 24 dp); ahora silueta completa. Cambia al elegir otro color (comprobado rosa ↔ naranja) |
| Panel: tipos de trazo | PASS: 6 tipos, el armado `checked=true`; con 3 columnas se cortaban los nombres → 2 columnas y 12 sp |
| Punteado | PASS: vista previa y trazo en el lienzo en puntos; sin deslizador de longitud |
| Discontinuo, Continuo | PASS en el lienzo (`input stylus`) |
| Caligrafía, Velocidad, Afilado | Se arman (accesibilidad); con trazos rectos y uniformes simulados la diferencia de grosor es sutil. Comprobar con S Pen: PENDIENTE |
| Grosores fino/medio/grueso | PASS visual (medio marcado con anillo); efecto en el trazo PENDIENTE de revisar con S Pen |
| Tipo del boli tras reiniciar la app | Vuelve a Continuo (no se guarda el último tipo: requeriría un ajuste nuevo) |
| Lienzo de prueba | `prueba_an105.xcanvas` creado con trazos de prueba; las notas del propietario no se tocaron |

## AN1-06 — pruebas a fondo en la tablet (2026-12-03)

SM-X400, Android 16, 90 Hz, USB. Debug salvo donde dice release (release firmada con la clave de depuración, instalada aparte y desinstalada al terminar).

### Rendimiento

| Medida | Debug | Release | Referencia AN1-01 (debug) |
|---|---|---|---|
| Arranque en frío (`am start -W`, 5 veces) | 1 806–2 073 ms, mediana ~1 935 | 696–814 ms, mediana ~719 | mediana 1 890 |
| Arranque en caliente | 82–118 ms | — | — |
| PSS en reposo (inicio) | ~175 MB | ~78 MB | ~174 MB |
| PSS con nota y lienzo abiertos | ~315 MB | — | 246 MB (lienzo vacío) |
| Abrir Preferencias, peor fotograma | 450–500 ms → 230–250 ms tras el arreglo | 143 ms la 1.ª vez, ~50 ms después | — |
| Volver a Inicio, peor fotograma | 150–175 ms | 14–38 ms | — |
| Abrir nota / lienzo, peor fotograma | 158 / 138 ms | — | — |
| Escribir 6 trazos con el lápiz (capa de UI) | 120 fotogramas, máx. 16 ms | — | — |

Causa de la lentitud de Preferencias: se componían las 7 tarjetas en el mismo fotograma; la de Apariencia (12 paletas, compuestas al medir) y la de Barra son las más caras. Arreglo: las tarjetas entran una por fotograma tras mostrarse la pantalla.

### Fallos encontrados y arreglados

1. **Láser: el punto se apagaba con el lápiz quieto** (al segundo). Ahora la cabeza queda encendida mientras el lápiz apoya.
2. **Láser: la palma pintaba rastros y el dedo no desplazaba la página.** El láser pasa a leerse en la actividad (como el cuentagotas): solo el lápiz apunta, el dedo desplaza y hace zoom, un toque de dedo hasta 600 ms después del lápiz (apoyado o flotando) se descarta como palma. Test JVM `LaserTest`.
3. **Láser: con la barra flotante el lápiz no podía tocar la barra.** La barra queda fuera de la zona del láser. Probado: apagar el láser con el lápiz desde la barra.
4. **Láser: la capa se anunciaba como «Puntero láser»** (dos elementos con el mismo nombre para TalkBack). Quitado.
5. **Nota adhesiva en modo oscuro: texto blanco sobre amarillo, ilegible.** Las notas adhesivas nuevas llevan tinta oscura fija. Las creadas antes del arreglo siguen con el color automático.
6. **Segunda barra cortada en vertical con el panel lateral abierto.** Ahora se desplaza en horizontal.
7. **Preferencias lenta al abrir** (ver arriba).

### Recorrido sin fallos

Barra minimalista en nota y lienzo; segunda barra con boli (tipos, grosores, colores), subrayador y borrador; trazo discontinuo; nota adhesiva; texto libre sin franja de formato; cerrar y reabrir nota (contenido conservado); panel lateral; búsqueda (Atrás cierra la búsqueda y luego vuelve a la biblioteca); lienzo (abrir, desplazar, panel del boli); Preferencias en horizontal y vertical; biblioteca en vertical; modo oscuro.

Estrés: `monkey` limitado a la app, 3 rondas (1 500 + 3 000 + 3 000 eventos, semillas 42, 7, 1234): **0 cierres, 0 ANR**. En el log solo ruido gráfico del sistema (buffers rechazados al redimensionar). Monkey cambió el color de acento y el zoom de la nota de prueba.

### Pendiente

- Desplazar la segunda barra en vertical (no comprobado), S Pen real (presión, palma real, botón, latencia), TalkBack completo, pantalla dividida.
- La tablet se bloqueó al final de la sesión: sin restablecer Preferencias tras monkey. Datos de prueba en la tablet: nota `untitled_2` y carpeta vacía «nueva» (creada por un toque de prueba).
- El botón del boli se anuncia con el tipo armado («Discontinuo») en vez de «Bolígrafo».
