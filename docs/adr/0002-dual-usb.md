# ADR 0002 · Primer ensayo de AtlasNotes Dual

13 de diciembre de 2026. Alcance experimental para compilaciones debug, dentro de la PR de fases 8 y 9 por decisión del propietario.

## Decisión

El PC inicia el ejecutable Rust de forma manual, como usuario normal. Usa Tokio, Axum y Rustls. El navegador recibe HTML y JavaScript locales con Canvas 2D. La aplicación Android no incorpora dependencias para Dual. Un socket Unix en el espacio abstracto conecta con el reverse de ADB y evita añadir permisos IP a Android. TLS 1.2 con certificado efímero y pin SHA-256 de la clave pública identifica el PC antes de enviar el secreto de sesión. El navegador recibe una credencial distinta de un solo uso. El puerto web 18765 deja libre el 8765, ocupado en el primer equipo.

La prueba usa peticiones HTTP de mismo origen en la interfaz web y mensajes con longitud sobre TLS en USB. No hay WebSocket, compilación TypeScript, servidor Android ni comunicación con una red externa. El intercambio completo de trazos está acotado y orientado a pruebas pequeñas. Se descarta ampliar el límite sin sincronización incremental, control de congestión y medidas físicas.

## Frontera con el editor

- La cabecera Focus en EditorActivity y la barra alternativa InfiniteToolbar abren DualButton. El diálogo identifica la pizarra y permite lectura o dibujo. La sesión se cierra al pausar, retirar la barra o cambiar de documento.
- InfiniteEditor publica tinta provisional desde publishWetStroke y señala cambios desde markDirty. Se toma una copia acotada en el hilo del editor. La codificación y el transporte se ejecutan en otro hilo.
- Las adiciones del PC pasan por InfiniteDocument.add, AddCanvasItem, History y markDirty. Mantienen la tinta provisional local y se aplazan durante el gesto local. El usuario puede deshacer en la tablet. No se toca el formato ni el motor nativo.
- El guardado del editor usa saveCanvasGuarded y writeCanvasSafely, con posibilidad de bifurcación ante cambios externos. La sesión no dispone de una señal que acredite la persistencia de una revisión concreta. Solo comunica aceptación en memoria.

## Riesgos y reversibilidad

ADB concede amplios privilegios de depuración al host. Usar un PC propio, sin extensiones no confiables y sin procesos de terceros con acceso a la terminal. Un sitio web ajeno no debe poder autorizarse. El servidor comprueba Host, Origin, token, permiso de edición, límites y caducidad. Un proceso local puede provocar denegación de servicio. No se garantiza aislamiento frente a un equipo comprometido. Los secretos se muestran en la terminal y no se incluyen en URLs ni registros del programa. La página recibe datos en memoria con cache-control no-store y política de contenido local.

El módulo Rust y el navegador se pueden retirar juntos. La edición autónoma sigue funcionando sin helper ni cable. El gate para habilitar documentos reales queda abierto hasta acreditar recuperación, durabilidad, escalabilidad y revisión de seguridad.
