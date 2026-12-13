# AN8-03 · TexTeller en la SM-X400

12 de diciembre de 2026 · APK debug ARM64. La inferencia se ejecutó en la tablet con ONNX Runtime y cuatro hilos. Las ocho imágenes son recortes de trazos sintéticos de la pizarra de prueba. Se guardan con sus referencias en `scripts/perf/formula-samples/`. No se incluyeron pesos en el APK.

## Resultado

La prueba intentó instalar un conjunto inválido con un tokenizador vacío sobre una copia aislada. La validación lo rechazó. A continuación se abrió esa misma copia en 1.985 ms y se reconocieron correctamente las ocho fórmulas. La comparación elimina espacios y normaliza flechas y paréntesis ajustables.

| Muestra | Caso | Inferencia en ms | PSS tras la lectura en KiB |
|---|---|---:|---:|
| 00 | Exponentes | 2208 | 633759 |
| 03 | Fracciones | 4614 | 710457 |
| 06 | Integral | 6327 | 712328 |
| 07 | Sumatorio finito | 5033 | 715730 |
| 08 | Límite | 3800 | 709178 |
| 12 | Raíz y fracción | 4213 | 711534 |
| 17 | Derivada | 2493 | 706778 |
| 24 | Serie infinita | 4243 | 711970 |

Mediana 4,228 s. P95 por rango más próximo 6,327 s, que con ocho casos coincide con el máximo. PSS máximo observado tras una lectura de 699 MiB para el proceso completo. No se midió el pico durante la inferencia. El ensayo reutiliza una sesión, mientras que la pizarra abre el modelo por selección. La espera en el editor incluye esa carga y la preparación del recorte.

## Reproducción

Con la tablet autorizada y el modelo local en una ruta absoluta, ejecutar desde la raíz del proyecto. El script usa GNU tar, crea una carpeta exclusiva en la caché del paquete de laboratorio y retira solo esa copia al terminar. No requiere abrir ninguna nota.

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew -PatlasLab -Pandroid.injected.build.abi=arm64-v8a :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/intermediates/apk/debug/app-debug.apk
adb install -r -t app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk
bash scripts/perf/probe_formula.sh "$MODEL_DIR" "$PWD/scripts/perf/formula-samples"
```

Huellas SHA-256 del modelo utilizado

```text
0ec884e7ea9c1858c49c4f0b7b2460b3997ba8fa871eec054dd501cce552d29c  onnx/decoder_model_int8.onnx
4b478e6dbc05b83615e1760b625b20a42648c36ace766682a247dacba8ceab27  onnx/encoder_model_int8.onnx
ec4ca954798a092faf6fefcfa47fb5f85d76cdf6ab170b624ae1a683d53dae14  tokenizer.json
```

## Límites

Pendiente probar con S Pen real, selector de documentos, edición, inserción, cancelación desde el editor y modo avión. Estas ocho muestras ya se usaron en el PC. Son una prueba de regresión y no permiten estimar la precisión general. Conviene medir el tiempo completo por selección y la memoria al cancelar y volver a intentar antes de plantear mantener el modelo en memoria.

## 13 de diciembre · De la tinta a la fórmula visible

Se corrigió la inserción de código literal en un pósit. La pizarra usa un PNG transparente del mismo renderizado que muestra la vista previa. El LaTeX se puede editar o copiar antes de insertar. El objeto insertado es una imagen con el color elegido según el papel en ese momento. La tinta manuscrita se conserva. Los pósits existentes permanecen intactos.

![Ocho fórmulas generadas por la tablet](AN8-03_FORMULAS.jpg)

Se usó la misma SM-X400, los mismos pesos verificados por SHA-256 y los mismos recortes. La pantalla de ensayo debug usa las fuentes del editor. La prueba ejecuta FormulaRuntime, genera cada PNG con FormulaImage y lo vuelve a decodificar. Las ocho salidas coincidieron con las referencias y se revisaron visualmente. Para conservar las imágenes, añadir al comando del script un tercer argumento con la carpeta de destino. Tiempos en milisegundos.

| Caso | Apertura | Codificador | Decodificador | Dibujo | PNG | Lectura y renderizado |
|---|---:|---:|---:|---:|---:|---:|
| 00 | 2078 | 704 | 1384 | 98 | 52 | 4404 |
| 03 | 0 | 687 | 2617 | 41 | 43 | 3400 |
| 06 | 0 | 684 | 2539 | 51 | 56 | 3339 |
| 07 | 0 | 684 | 3383 | 78 | 80 | 4234 |
| 08 | 0 | 695 | 2453 | 50 | 60 | 3270 |
| 12 | 0 | 710 | 2695 | 60 | 76 | 3549 |
| 17 | 0 | 707 | 1283 | 25 | 34 | 2060 |
| 24 | 0 | 711 | 2702 | 51 | 47 | 3520 |

El total incluye preprocesado, entrega entre hilos y pequeñas diferencias de reloj. Las siete lecturas siguientes a la primera tuvieron una mediana de 3,400 s con PNG. El PSS máximo muestreado fue de 795.907 KiB (777 MiB) con la actividad de prueba. Por ese consumo se reutiliza una sola sesión durante 20 segundos desde la última lectura, con cierre al pasar a segundo plano o recibir avisos de memoria. El modelo evita copiar al montón Java el tensor intermedio.

El coste dominante está en el decodificador, que vuelve a procesar el prefijo en cada paso. Para reducirlo más, evaluar aparte un decodificador con caché de claves y valores y comparar memoria, precisión y tiempo sobre las mismas muestras. La ejecución anterior también reutilizaba una sesión en el ensayo, aunque el editor la abría en cada lectura. No atribuir la variación de tiempos entre muestras a una mejora porcentual controlada.

Pendiente verificar con S Pen el diálogo completo, el guardado y reapertura de la imagen en una pizarra, cancelación y reintento, contraste al cambiar de fondo y cierre por inactividad. Los tiempos de la tabla excluyen el recorte de la selección y la escritura del archivo en la pizarra.
