# AtlasNotes 0.9.0 en evaluación

## Qué cambia

La incorporación al final conserva el orden del resto y amplía los límites en caché. Los índices entregados a un gesto se conservan hasta que termine. A partir de 16 cortes, el borrado y su historial validan las referencias antes de reconstruir la parte afectada de la lista en una pasada. La carga publica también el último bloque. El primer ensayo se quedó en 5.000 de 10.000 elementos hasta el siguiente repintado. Para comparar, se corrigió ya en la referencia.

El perfil equilibrado procesa bloques de 5.000 elementos, con cuatro hilos al abrir una sesión de fórmulas. Durante los 750 ms tras iniciar una interacción, usa 1.200 y dos hilos. Ahorro de batería, presión de memoria o estado térmico moderado activan el perfil de 900 y dos hilos durante al menos 30 s. La vida de la sesión inactiva baja de 20 a 3 s. Las consultas se realizan fuera del hilo de interfaz, como máximo una vez cada cinco segundos y sin sondeo periódico en reposo. No se cambia la precisión de los trazos.

## Método

Samsung SM-X400, CP2A.260605.016.X400XXS8DZK3, API 37, 1320 × 2112, 90 Hz, RAM 5.841.464 KiB. USB, 54 %, ahorro desactivado, estado térmico inicial 0. Temperatura de batería de referencia 24,3 °C y primera candidata 24,6 °C. Pruebas debug ARM64 del 13 de diciembre de 2026. Base de integración `bb0848de741b`. La referencia es una compilación local con fase 8 y repintado final. No equivale al XNotes original ni a una versión publicada.

- Referencia 0.8.0 SHA-256 `274f265b209a08d7ffb1db3722ab855f57d46f01a03608d76e65c183340cd1d9`.
- Primera candidata 0.9.0 SHA-256 `4d33ef4135306c33188636c0f1fefa43a21f6b39c306c15796c440102d1a4cc9`.

Cada trazo tiene ocho muestras separadas seis unidades en X, Y sinusoidal y presión 1. Malla dispersa de 400 columnas a 80 × 40, densa de 36 columnas a 55 × 11 con repetición cada cien filas. Se mide desde la entrega de un documento en memoria hasta que GL declara todos los elementos. No incluye lectura de disco. Tras la carga se toman PSS y 120 intervalos de Choreographer con pan y zoom y después 25 altas cronometradas en el hilo principal, incluida la comprobación de pertenencia. El PSS puede incluir memoria retenida del escenario anterior. Se descartó una primera trayectoria sin tinta visible.

## Comparación inicial

| Trazos | Carga ms antes / después | Alta P50 µs antes / después | Alta P95 µs antes / después | Visibles al final | GL FPS al final antes / después |
|---|---:|---:|---:|---:|---:|
| 0 | 5 / 8 | 485 / 385 | 1090 / 870 | 0 | 88 / 89 |
| 1.000 | 361 / 355 | 1233 / 167 | 1974 / 374 | 96 | 89 / 89 |
| 10.000 | 2255 / 2228 | 1426 / 137 | 8223 / 220 | 800 | 89 / 89 |
| 25.000 | 5227 / 5260 | 5731 / 151 | 15882 / 249 | 1280 | 89 / 89 |
| 50.000 | 10217 / 10291 | 13974 / 122 | 43175 / 184 | 1280 | 89 / 89 |
| 100.000 | 21489 / 21497 | 28039 / 76 | 85638 / 119 | 1280 | 89 / 89 |
| 10.000 densos | 1833 / 1887 | 1540 / 73 | 3651 / 141 | 9722 | 89 / 90 |

Al cortar 1.000 trazos de 100.000, la mediana de cuatro rondas pasó de 310,8 a 68,0 ms. Deshacer pasó de 2.035,6 a 17,1 ms y rehacer de 265,0 a 13,7 ms. Se comprobó el orden original tras cada ciclo. Son operaciones sobre el documento. La prueba no incluye la latencia física del S Pen.

Perfetto durante 45 s, 125 marcadores AN9.add por captura. Media de 6,009 a 0,249 ms y P95 de 20,060 a 0,438 ms. P95 de eglSwapBuffers de 2,358 a 2,395 ms sobre 708 y 662 muestras. Dos errores de análisis de systrace por captura. FrameTimeline no permitió identificar de manera fiable todas las presentaciones de SurfaceView. No se acredita el objetivo del 99 % dentro de plazo. Las trazas completas se conservan fuera del repositorio.

PSS en KiB de 380.326 a 396.196 con 10.000 y de 1.430.394 a 1.427.911 con 100.000. La escena completa ocupa 283.124.288 bytes de búferes GL en el último nivel. Sigue pendiente reducir la construcción y la retención de geometría fuera de la zona visible.

## Reproducción

Con un dispositivo autorizado y aislado, usar JDK 21 y la variante de laboratorio. Verificar el paquete antes de instalar. Para Perfetto, iniciar una captura con `scripts/perf/phase9.pbtxt` tres segundos antes de la prueba corta y consultar con `scripts/perf/phase9.sql`.

```bash
./gradlew -PatlasLab -Pandroid.injected.build.abi=arm64-v8a :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/intermediates/apk/debug/app-debug.apk
adb install -r -t app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk
bash scripts/perf/probe_performance.sh short
bash scripts/perf/probe_performance.sh dense
bash scripts/perf/probe_performance.sh mixed
bash scripts/perf/probe_performance.sh endurance
```

El ensayo de duración añade un trazo por ronda, borra, deshace, desplaza la cámara y cambia el zoom. Cada diez rondas escribe en caché y verifica el recuento al reabrir. La primera ejecución agotó el límite de espera de 60 s de Choreographer tras el último guardado confirmado a los 764 s. No se determinó la causa. Esta prueba no cubre recuperación tras muerte del proceso.
