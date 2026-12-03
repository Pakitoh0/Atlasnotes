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
