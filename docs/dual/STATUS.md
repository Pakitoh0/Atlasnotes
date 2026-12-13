# Dual 0.1 · Ensayo USB

Solo para una pizarra sintética pequeña en una compilación debug. El estado de la sesión es independiente del guardado de la tablet. [Decisión, riesgos y mapa del código](../adr/0002-dual-usb.md) · [Pruebas](TEST_REPORT.md).

## Uso en Linux

1. Cierra otros ensayos, utiliza un PC de confianza y un único dispositivo de pruebas con ADB por USB autorizado. No hace falta activar la depuración por Wi-Fi.
2. En la carpeta `dual`, ejecuta `cargo build --locked --release`. La compilación requiere Rust, CMake, un compilador C y acceso a las dependencias de Cargo. El programa ya compilado funciona sin Internet.
3. Comprueba el dispositivo con `adb devices -l`. Ejecuta `./run.sh SERIAL_USB` en la misma carpeta. El programa solo escucha en 127.0.0.1. Si existe el túnel de otro proceso, el arranque se cancela.
4. Abre [Dual](http://127.0.0.1:18765/) en una pestaña e introduce la clave Web de la terminal. En la pizarra de ensayo abre Dual, comprueba el título e introduce la clave Tablet completa, incluida la huella y el punto. Las claves caducan a los tres minutos. La edición está desactivada de inicio. Marca «Permitir dibujar desde este ordenador» antes de conectar para probarla.
5. Dibuja en la tablet o con el ratón. Usa Mover, la rueda y Encuadrar para cambiar la cámara del PC. Un trazo aceptado puede deshacerse en la tablet. Comprueba su presencia y el guardado local antes de cerrar.
6. Desconecta desde la tablet, el navegador o con Ctrl+C en la terminal. Si el cable se desconecta o el proceso termina de forma abrupta, verifica `adb -s SERIAL_USB reverse --list`. Retira únicamente el túnel propio con `adb -s SERIAL_USB reverse --remove localabstract:atlasnotes-dual` si sigue apuntando a tcp:8766. No detengas ADB globalmente. Revoca la depuración USB del PC cuando deje de ser necesaria.

## Contrato de la prueba

Una conexión TLS por sesión a través del túnel localabstract:atlasnotes-dual hacia tcp:8766. Prefijo de cuatro bytes en orden de red y JSON UTF-8 de hasta 64 KiB. La tablet verifica el pin antes de enviar la versión 1 y el secreto de 192 bits. El PC devuelve la versión y una operación o un objeto vacío. El canal vincula una sesión a un documento. Los identificadores son consecutivos por conexión y los ya aceptados se descartan. La tablet asigna revisión, autoriza las adiciones y proyecta solo tinta. La representación web aproxima el color y el ancho. Las demás propiedades y objetos permanecen en la tablet.

Una clave web de un uso da acceso a un token en memoria, válido para una pestaña. Hay como máximo 16 operaciones en cola, con 2 a 1.024 puntos cada una y coordenadas limitadas a ±1.000.000. La instantánea de ensayo admite hasta 512 elementos, 2.400 muestras en total o el tamaño máximo de mensaje, lo que se alcance primero. Al detectar exceso se cierra la sesión. Los cambios locales se conservan. Tras desconectar se requiere una autorización nueva. Las operaciones pendientes pueden perderse.

## Pendiente antes de Dual Core

- Sustituir las instantáneas pequeñas por operaciones incrementales con IDs persistentes, segmentos y reanudación. Validar pérdida de conexión, muerte de proceso, cambios concurrentes y guardado antes de confirmar durabilidad.
- Medir latencia del S Pen, tráfico, CPU y memoria con 10.000 y 100.000 trazos conectados. Validar accesibilidad, traducciones y navegador en ambos temas. Revisar dependencias y seguridad.
- Ampliar edición desde el PC con teclado, selección, imágenes y borrado. Quedan fuera de este ensayo PDF, modo espejo y delegación de trabajo al ordenador.
