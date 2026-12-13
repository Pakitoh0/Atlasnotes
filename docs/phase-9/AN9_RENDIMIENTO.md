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

## Duración y memoria

La repetición con la primera candidata completó 1.800 s y 618 rondas. Se comprobaron 62 ciclos de escritura y reapertura por CanvasCodec con igualdad de recuento. Último control a los 1.779 s con 10.636 elementos. PSS en los controles de 216.340 a 272.909 KiB, mediana 224.102 KiB. No se repitió la espera agotada. El recuento no acredita identidad byte a byte ni recuperación tras un cierre forzado. El ensayo se hizo por USB, por lo que no mide autonomía.

Después se cambió la reserva de búferes para agotar primero el espacio disponible y se liberó la cinta reconstruible de los trazos terminados tras construir la escena. La prueba JVM verifica igualdad exacta de posiciones, desplazamientos e índices tras regenerarla. El importador de fórmulas limita cada archivo de pesos a 512 MiB y el tokenizador a 8 MiB antes del análisis. La sesión larga precede a estos cambios y a Dual.

## Último ensayo de la rama con Dual desactivado

APK de laboratorio SHA-256 `54251b09afdc5220a940904e3a9362aa195485d5f6759d40301ac4176e9e23bc`. Mismo hardware. USB, estado térmico inicial 0. Cada serie arranca un proceso de instrumentación. Las escenas mixtas añaden un rectángulo por cada cien trazos. Sin PDF. FPS es la muestra del último segundo de GL y los intervalos son callbacks de la interfaz, no mediciones físicas del lápiz.

| Serie | Trazos | Figuras | Carga ms | PSS KiB | Visibles | FPS GL | Intervalo P50/P95/P99 µs | Alta P50 / P95 µs |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Dispersa | 0 | 0 | 6 | 307771 | 0 | 89.0 | 11160/11209/11217 | 560 / 959 |
| Dispersa | 1000 | 0 | 390 | 308940 | 96 | 89.0 | 11155/11216/11242 | 171 / 388 |
| Dispersa | 10000 | 0 | 2267 | 399052 | 800 | 89.0 | 11162/11193/11227 | 216 / 359 |
| Dispersa | 25000 | 0 | 5269 | 544263 | 1280 | 89.0 | 11155/11227/16666 | 126 / 196 |
| Dispersa | 50000 | 0 | 10220 | 811215 | 1280 | 89.0 | 11161/16666/16666 | 73 / 166 |
| Dispersa | 100000 | 0 | 20163 | 1122154 | 1280 | 89.0 | 11161/11275/11752 | 76 / 107 |
| Mixta | 1000 | 10 | 411 | 324717 | 105 | 89.0 | 11164/11221/11262 | 292 / 557 |
| Mixta | 10000 | 100 | 2302 | 405569 | 895 | 89.0 | 11155/11259/11380 | 193 / 257 |
| Mixta | 25000 | 250 | 5368 | 497481 | 1517 | 89.0 | 11155/11227/11249 | 213 / 396 |
| Mixta | 50000 | 500 | 10341 | 910522 | 1755 | 89.0 | 11163/11242/11305 | 75 / 166 |
| Mixta | 100000 | 1000 | 20495 | 1245717 | 1964 | 89.0 | 11158/11260/11666 | 78 / 125 |
| Densa | 1000 | 0 | 408 | 296838 | 972 | 89.0 | 11163/11215/11269 | 517 / 619 |
| Densa | 10000 | 0 | 2136 | 366099 | 9722 | 89.0 | 11156/11244/11415 | 96 / 145 |
| Densa | 25000 | 0 | 5272 | 551538 | 24305 | 42.0 | 11160/11278/11374 | 99 / 300 |
| Densa | 50000 | 0 | 10263 | 900324 | 47222 | 16.0 | 11111/11549/12183 | 80 / 139 |
| Densa | 100000 | 0 | 20217 | 1131282 | 88888 | 4.0 | 11111/11617/22222 | 117 / 233 |

La serie dispersa con 100.000 trazos pasó de 1.430.394 a 1.122.154 KiB y de 21.489 a 20.163 ms frente a la referencia. Alta mediana de 28.039 a 76 µs. Con 10.000 trazos la carga pasó de 2.255 a 2.267 ms y el PSS de 380.326 a 399.052 KiB. Se necesita repetir en condiciones controladas antes de atribuir cambios pequeños a la aplicación. La memoria y apertura siguen fuera de presupuesto.

**Gate abierto.** Pendientes consumo sin USB, S Pen real, perfiles bajo presión térmica, arranque en frío de distribución, pérdidas de fotogramas, objetos y PDF en cargas mixtas, recuperación forzada, revisión de licencias de los pesos y auditoría de seguridad. Las pruebas de Dual usan otra pizarra pequeña y se documentan [por separado](../dual/TEST_REPORT.md).

El límite más acusado está en la escena densa. GL terminó a 42, 16 y 4 FPS con 25.000, 50.000 y 100.000 trazos respectivamente. En la última muestra había 88.888 elementos visibles y 2.778 llamadas de dibujo. La siguiente prueba debe comparar la reutilización de regiones estáticas al mover la cámara y medir el coste de sobrepintado sin perder precisión de tinta. El hilo de interfaz siguió recibiendo callbacks rápidos aunque GL apenas dibujaba.
