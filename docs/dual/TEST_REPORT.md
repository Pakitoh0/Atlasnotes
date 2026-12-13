# Dual · Evidencia de ensayo del 13 de diciembre de 2026

- PC Linux. Ejecutable local optimizado de 6.234.456 bytes, SHA-256 `f7b84447207e15fb16cb8d0c99d2eb37d28248ddedaf694f8009d460df3c652e`. Cuatro pruebas Rust correctas, fmt y Clippy con advertencias como errores, verificación de sintaxis de JavaScript y Bash.
- Se comprobaron rechazo de Origin nulo y ajeno, coincidencia de Host, límites de entrada, caducidad de credenciales, rechazo de segundo canje, lectura sin permiso de escritura, cola llena y revocación. Acceso con una clave nueva desde Chromium local.
- Android. Preflight con 2.993 pruebas JVM correctas, 16 pruebas de CI, paridad de 1.289 entradas y compilación debug. El APK normal pesa 78,0 MB y su SHA-256 es `d8f8f18f2e4bbb449f334284a89332d43c7c03bc3287a6c65058f377a3ee635f`. Se inspeccionaron los permisos empaquetados con aapt, sin INTERNET ni ACCESS_NETWORK_STATE.
- El análisis de lint mantiene un aviso por el gestor de confianza personalizado. Se requiere revisión independiente del pin y pruebas de identidad equivocada antes de ampliar el uso. No se instaló una CA global.
- El ensayo en tablet emplea exclusivamente la variante de laboratorio, cuyo SHA-256 es `54251b09afdc5220a940904e3a9362aa195485d5f6759d40301ac4176e9e23bc`. El reverse de ADB se creó sin reemplazar túneles existentes y se comprobó su retirada.

## Resultado USB

La tablet SM-X400 publicó dos trazos de ensayo. Chromium recibió la proyección y se dibujó una línea con 30 pasos de ratón automatizados. Android marcó la pizarra como modificada. Deshacer devolvió el recuento a dos y rehacer a tres. Se añadió otro trazo desde el editor en la tablet. Chromium comprobó el identificador de aceptación 1 y los cuatro elementos. Al sustituir el documento por otro vacío se cerró la sesión y el navegador retiró el lienzo. La instrumentación terminó correctamente.

![Pizarra de ensayo tras el intercambio](ensayo.png)

La prueba automatizó la entrada de claves en el paquete de laboratorio y el navegador. No prueba la escritura física con lápiz ni el diálogo manual Android. No se verificaron reinicio, recuperación de operaciones en vuelo, identidad incorrecta, lectura con documentos personales ni la escala de producción. Usar solo datos de ensayo.
