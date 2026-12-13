# AtlasNotes 0.8.0 · Reconocimiento local

## Uso en la pizarra

- **Texto.** Seleccionar los trazos de una línea y abrir Más → Reconocer texto. Revisar la lectura, elegir una alternativa si existe y editar el resultado. «Insertar al lado» añade un pósit sin tocar la tinta. «Sustituir los trazos originales» es opcional, se deshace en un paso y se oculta con grupos o trazos bloqueados. Una selección mixta se rechaza para proteger los demás objetos.
- **Fórmula.** Seleccionar tinta y abrir Más → Fórmula a LaTeX. Comprobar la vista previa, corregir con «Editar LaTeX» y copiar LaTeX o Markdown antes de insertar. El resultado colocado en la pizarra es un PNG transparente y conserva la escritura. Para editar otra vez el código, partir de la tinta conservada o de una copia del LaTeX. No resuelve operaciones.
- **Figuras.** Más → Corregir figuras propone el ajuste. Cancelar conserva los originales. Aplicar agrupa la sustitución en un solo paso de historial.

## Preparación y licencias

En Ajustes, importar los modelos desde almacenamiento local en una tablet ARM64. Las opciones de reconocimiento correspondientes aparecen al preparar cada modelo. Los archivos se pueden sustituir o retirar desde Ajustes. La aplicación no descarga pesos ni necesita cuenta. No se incluye ML Kit. El entorno de ONNX se inicia con telemetría desactivada.

| Componente | Referencia | Uso |
|---|---|---|
| Texto | [PaddleOCR latino](https://huggingface.co/PaddlePaddle/latin_PP-OCRv5_mobile_rec), [modelo ONNX de RapidOCR](https://huggingface.co/pitapo/rapidocr/blob/main/onnx/PP-OCRv5/rec/latin_PP-OCRv5_rec_mobile_infer.onnx), Apache-2.0 según las fichas | 7.904.513 bytes. Un solo archivo para español e inglés. |
| Fórmulas | [TexTeller ONNX](https://huggingface.co/onnx-community/TexTeller-ONNX), Apache-2.0 según la ficha | Codificador y decodificador int8 con tokenizer.json. [Huellas y medidas](AN8-03_TABLET.md). |
| Ejecución | [ONNX Runtime](https://github.com/microsoft/onnxruntime/blob/main/LICENSE), MIT | Runtime Android 1.32.0 ya presente en la copia de trabajo. |
| Muestras | [Caveat](https://github.com/google/fonts/tree/main/ofl/caveat), OFL | Solo para generar imágenes sintéticas con Pillow en el ordenador. |

Solo se admite el archivo latino verificado con SHA-256 `b20bd37c168a570f583afbc8cd7925603890efbcdc000a59e22c269d160b5f5a`. El diccionario integrado usa la última clase para el espacio y la primera para el blanco CTC. La importación valida tamaño y contenido en un temporal antes de renombrarlo. El reconocedor procesa la imagen de una línea con altura 48, ancho acotado y hasta tres propuestas. La segmentación de párrafos y el orden temporal de los trazos quedan fuera del modelo visual. Los pesos no se distribuyen en el APK. Antes de redistribuirlos hay que revisar condiciones de los datasets y avisos aplicables.

## Prueba reproducible

Los PNG y las referencias están en `scripts/perf/phase8-samples`. El generador `scripts/perf/phase8_samples.py` acepta la ruta de Caveat variable (SHA-256 `0bdb6b660482d31531b3945849fba5916b3ef8695da7024a9e6b9ee3c4157988`) y la carpeta de salida. Los 12 textos de desarrollo están separados de los 12 de evaluación. Las 12 fórmulas básicas se fijaron antes de medirlas, separadas de los ocho recortes usados para desarrollar la integración. La repetición de un lote ya medido es una prueba de regresión.

Con autorización, instalar ambos APK debug de laboratorio mediante actualización sin borrar datos, como en [el ensayo ARM64](AN8-03_TABLET.md). Usar conexión USB, anotar el estado de conectividad, activar modo avión y comprobar que el Wi-Fi está desconectado. Restaurar el estado inicial incluso si falla el ensayo. La carpeta indicada por LATIN_DIR debe contener el modelo con el nombre latin.onnx.

```bash
bash scripts/perf/probe_formula.sh "$MODEL_DIR" "$PWD/scripts/perf/phase8-samples/basic" "$OUTPUT_DIR" "$LATIN_DIR"
```

El ensayo usa una carpeta de caché exclusiva, una actividad debug sin exportar y una pizarra sintética con InfiniteEditor. No recorre el selector de archivos del sistema ni accede a documentos del usuario. La prueba de texto compara la primera opción sin corrección manual. Las fórmulas admiten solo normalización de espacios, flechas y paréntesis ajustables. Se exige al menos un 85 % de aciertos en fórmulas básicas, es decir, 11 de 12.

## Resultado de la SM-X400 · 13 de diciembre de 2026

APK 0.8.0-debug (2), SHA-256 `2dd4e7180b7d924ea59b146bb9c54d1e349ddc2c923f67b3a96bc226159e4fcb`. Prueba física por USB en modo avión. Se comprobó después que el modo avión estaba desactivado, con Wi-Fi y Bluetooth restablecidos. El manifiesto fusionado no solicita INTERNET ni ACCESS_NETWORK_STATE.

| Conjunto | Exactas | Mediana | P95 |
|---|---:|---:|---:|
| Texto en desarrollo | 12/12 | — | — |
| Texto independiente | 9/12 | 155 ms | 166 ms |
| Fórmulas básicas | 12/12 | 1.658,5 ms | 3.409 ms |
| Renderizado y PNG de las fórmulas | 12/12 generadas | 39 ms | 123 ms |

P95 por rango más próximo, igual al máximo con estos lotes. La primera fórmula incluye la apertura del modelo. PSS máximo muestreado tras inferencia de 758.479 KiB del proceso completo. El consumo puede superar esa cifra durante el cálculo. La sesión dejó de estar activa unos 20 s después de su último uso. Estos tiempos de debug no incluyen el gesto ni constituyen métricas de producción.

- **AN8-01.** Decisión definitiva de usar motores locales importables y prescindir de ML Kit. Sustituye la conclusión provisional de [viabilidad](AN8-01_VIABILIDAD.md) para F18.
- **AN8-02.** En el conjunto independiente, 4/6 en español y 5/6 en inglés. «Día de sol» perdió la tilde de «Día», «El río» perdió la tilde de «río» y «Final exam» perdió el espacio. Con trazos sintéticos en la pizarra se ofrecieron «Hi» y «H i». Se probaron cancelar, reintentar, insertar conservando la tinta, sustituir con texto corregido, deshacer y rehacer.
- **AN8-03.** Se superó el mínimo acordado del 85 % con seis expresiones lineales, tres con potencias y tres fracciones. Se verificó la cancelación y el reintento de «1+1», inserción, deshacer, rehacer y reapertura por CanvasCodec con igualdad de los bytes del PNG y recuento de trazos. [Más casos de desarrollo](AN8-03_TABLET.md).
- **AN8-04.** En modo avión se propuso un círculo y se comprobaron cancelar, aplicar y recuperar el trazo original con deshacer. Complementa la prueba física anterior en pizarra.
- **AN8-05.** Importación de texto con archivo válido y rechazo de sustitución inválida. Una sustitución de fórmula inválida dejó utilizable la copia anterior. Un solo trabajador para fórmulas. El modelo ES/EN también quedó instalado, previa autorización, en el espacio de la app debug y se volvió a verificar su huella tras actualizar.
- **AN8-06.** Criterios técnicos de reconocimiento verificados con datos sintéticos. Pendientes para la aceptación de uso real la escritura con S Pen del propietario, palma, TalkBack, distintas orientaciones y ambos temas, el recorrido manual por el selector de archivos y la revisión de fórmulas complejas con letra real. La instrumentación invoca acciones del editor y no simula cada pulsación de la interfaz. No se ha firmado ni publicado una versión de distribución.
