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
