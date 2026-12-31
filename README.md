<div align="center">

<a href="https://pakitoh0.github.io/Atlasweb/">
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/banner-oscuro.svg">
  <img src="docs/brand/banner-claro.svg" width="100%" alt="AtlasNotes. Apuntes a mano, solo tuyos. Cuadernos, pizarras y PDF, sin cuenta y sin Internet.">
</picture>
</a>

<p>
  <a href="https://github.com/Pakitoh0/Atlasnotes/releases/latest/download/AtlasNotes.apk"><img src="docs/brand/boton-descargar.svg" width="340" alt="Descargar AtlasNotes para Android"></a>
</p>

<p>
  <strong>¿Es tu primera vez?</strong> Ábrelo desde la tablet y sigue <a href="#instalar">estos tres pasos</a>.
</p>

<p>
  <a href="https://pakitoh0.github.io/Atlasweb/"><img src="https://img.shields.io/badge/Visita%20la%20web%20de%20AtlasNotes-3c69d8?style=for-the-badge" alt="Visita la web de AtlasNotes"></a>
</p>

<p>
  <a href="https://github.com/Pakitoh0/Atlasnotes/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/Pakitoh0/Atlasnotes/ci.yml?branch=main&style=flat-square&label=CI" alt="Estado de la CI"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0 o posterior">
  <img src="https://img.shields.io/badge/Kotlin-Compose-7f52ff?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin y Jetpack Compose">
  <img src="https://img.shields.io/badge/permiso%20de%20Internet-ninguno-3c69d8?style=flat-square" alt="Sin permiso de Internet">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licencia-MIT-orange?style=flat-square" alt="Licencia MIT"></a>
</p>

[Funciones](#funciones) · [Instalar](#instalar) · [Compilar](#compilar) · [Contribuir](#contribuir)

</div>

AtlasNotes es una app de apuntes para tablets Android con lápiz. Reúne cuadernos, pizarras infinitas y PDF
en una sola biblioteca, y todo se queda en tu tablet: la app no pide permiso de Internet.

## Funciones

### Escribir y dibujar

- **Tres plumas**: pluma de ave, estilográfica y bolígrafo, con trazo continuo, discontinuo o punteado y
  estabilizado opcional.
- **Subrayador** que, en un PDF, puede ajustarse al texto. También hay regla y puntero láser.
- **Cuadernos** con más de 20 tipos de papel (rayado, cuadrícula, puntos, Cornell, pentagrama...) y 16
  portadas.
- **Pizarra infinita** con pósits, tablas, figuras, vistas guardadas y conectores que siguen a los objetos.
- **Figuras limpias**: en la pizarra, la app corrige las figuras que dibujas a mano.

<p align="center">
  <img src="docs/screenshots/guia-plantillas.png" width="49%" alt="Selector de papel: rayado, cuadrícula, puntos, Cornell y otros">
  <img src="docs/screenshots/guia-portadas.png" width="49%" alt="Selector de portadas de cuaderno">
</p>

### Estudiar

- **PDF**: escribe encima y guárdalo. Al volver a abrirlo en AtlasNotes, tus trazos siguen siendo editables.
- **Audio**: graba la clase mientras escribes. La tinta queda vinculada a la grabación.
- **Repaso con cinta**: tapa lo que quieras memorizar y destápalo de uno en uno.
- **Calcular**: selecciona una operación con el lazo y la app escribe el resultado.
- **Texto y fórmulas**: convierte una fórmula manuscrita en LaTeX o, en la pizarra, una línea en texto.

### Personalizar

- **Ocho temas**: Predeterminado, Focus, Nórdico, Terminal, Plano, Teorema, Estudio y Manuscrito. Cada uno
  cambia los colores, las formas y el sitio de la barra, en claro y en oscuro.
- **15 añadidos** que cada tema activa y tú puedes poner o quitar en Ajustes: maquetar la nota, tablas que se
  calculan, comprobar los pasos de un desarrollo, reacciones químicas, bloques de código, regla a escala,
  probar bocetos de pantallas y llevar el documento a LaTeX, entre otros.
- **Barra a tu medida**: en cualquiera de los cuatro bordes y del 70 al 120 % de tamaño.

### Organizar y compartir

- **Biblioteca** con carpetas anidadas, etiquetas de color, favoritas y papelera.
- **Búsqueda global** en nombres, etiquetas, texto escrito con teclado, PDF y fórmulas LaTeX. No busca en la
  letra a mano ni en PDF escaneados.
- **Enlaces**: rodea algo con el lazo y enlázalo a otra nota, una página, una página de PDF o una vista de
  una pizarra. Cada nota muestra qué enlaces llegan a ella.
- **Exportar** a PDF, PNG o JPEG, la nota entera o un rango de páginas. Las pizarras también salen en
  páginas A4 para imprimir.

La interfaz está en español e inglés, y en parte en chino simplificado. Tiene modo claro y oscuro.

<details>
<summary><strong>Qué necesita el reconocimiento de texto y fórmulas</strong></summary>

Funciona en la propia tablet, sin conexión, y solo en dispositivos ARM de 64 bits (casi todas las tablets
actuales). Los modelos no vienen en la app: se descargan aparte y se importan desde **Ajustes**.

- Texto: [`latin_PP-OCRv5_rec_mobile_infer.onnx`](https://huggingface.co/pitapo/rapidocr/blob/main/onnx/PP-OCRv5/rec/latin_PP-OCRv5_rec_mobile_infer.onnx),
  unos 8 MB.
- Fórmulas, y «Calcular» con letra a mano: [TexTeller ONNX](https://huggingface.co/onnx-community/TexTeller-ONNX), codificador, decodificador
  y `tokenizer.json`, unos 320 MB en total.

Las figuras no necesitan ningún modelo. El reconocimiento se equivoca a veces, sobre todo con tildes y
fórmulas largas, así que revisa la vista previa.

</details>

### Pizarras grandes

Al mover una pizarra de **50.000 trazos** con todo a la vista, la app mantiene **91 fps**. Está medido en una
Samsung Galaxy Tab S10 Lite (SM-X400), con la pantalla a 90 Hz.

### Dual: tu nota en el PC (experimental)

Conecta la tablet por USB a un PC con Linux y la nota o pizarra abierta aparece en el ordenador, donde también
puedes dibujar y escribir texto. Si se suelta el cable, tienes 30 segundos para volver a enchufarlo sin perder
la sesión.

Por ahora necesita la depuración USB activada y la versión que compilas tú, porque la app de las releases no lo
incluye. El programa del PC está en [`dual/`](dual).

## Instalar

Hazlo desde la tablet donde quieras usar la app.

1. **Descarga.** Pulsa **[Descargar AtlasNotes](https://github.com/Pakitoh0/Atlasnotes/releases/latest/download/AtlasNotes.apk)** y espera a que termine. Si el navegador dice que
   el archivo puede ser dañino, pulsa **Descargar igualmente**: sale con cualquier app que no venga de Google
   Play.
2. **Abre el archivo.** Toca el aviso de descarga completada. Si ya no lo ves, abre **Archivos** o
   **Mis archivos**, entra en Descargas y toca `AtlasNotes.apk`.
3. **Instala.** La primera vez, la tablet te pedirá permiso: pulsa **Ajustes**, activa el interruptor, vuelve
   atrás y pulsa **Instalar**.

Para actualizar, repite los mismos pasos sin borrar la app. Tus notas se conservan.

<details>
<summary><strong>¿No te deja instalarla?</strong></summary>

- **Tablet Samsung**: entra en Ajustes → Seguridad y privacidad → **Bloqueador automático** y apágalo. Instala
  AtlasNotes y vuelve a encenderlo.
- **Aviso de Google Play Protect**: si la has descargado desde aquí, pulsa **Más detalles** y después
  **Instalar de todas formas**.
- **«No es compatible»**: hace falta Android 8.0 o posterior. No funciona en iPad ni en ordenadores.

</details>

| | |
|---|---|
| **Android** | 8.0 o posterior |
| **Probada en** | Samsung Galaxy Tab S10 Lite (SM-X400) con S Pen |
| **Texto y fórmulas a mano** | Solo en tablets ARM de 64 bits |

<details>
<summary><strong>Comprobar que el APK es el original</strong></summary>

Cada release trae `SHA256SUMS.txt` y `release-info.json`, con la huella del APK y la del certificado de
firma. Descarga `AtlasNotes-X.Y.Z.apk` y
`SHA256SUMS.txt` desde [Releases](https://github.com/Pakitoh0/Atlasnotes/releases), en la misma carpeta:

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs AtlasNotes-X.Y.Z.apk
```

La huella SHA-256 del certificado debe ser la misma en todas las versiones. Si cambia, no instales.

</details>

## Tus datos

- No hay cuenta, anuncios ni telemetría.
- La app no tiene el permiso `INTERNET`, y la CI comprueba que ninguna biblioteca lo añada.
- El micrófono se pide la primera vez que grabas audio.
- Cada nota es un archivo ZIP con un JSON y tus imágenes dentro. También se abren los `.xnote` y `.xcanvas`
  de XNotes.

**Copia de seguridad.** AtlasNotes no entra en la copia automática de Android, así que conviene hacer la tuya.
Selecciona tus carpetas en la biblioteca y pulsa **Copia de seguridad…** para guardarlas en un archivo
`.atlasnotes`. Con **Nuevo → Restaurar copia de seguridad…** vuelven en una carpeta nueva, sin sobrescribir
nada. Los ajustes se guardan aparte, desde **Ajustes**.

## Compilar

Requisitos: JDK 21, Android SDK 36, NDK 27.0.12077973 y CMake 3.22.1.

```bash
git clone https://github.com/Pakitoh0/Atlasnotes.git
cd Atlasnotes
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Cambia `JAVA_HOME` por la ruta de tu JDK 21. La versión que compilas se instala como una app aparte, con
sus propias notas.

<details>
<summary><strong>Cómo está organizado el código</strong></summary>

Las rutas de la app parten de `app/src/main/java/com/atlasnotes/`.

| Carpeta | Qué contiene |
|---|---|
| `core/` | Modelo, trazos, historial, búsqueda, enlaces y cálculo. Kotlin sin dependencias de Android |
| `canvas/` y `gl/` | Dibujo de las páginas y de la pizarra infinita (OpenGL ES 3) |
| `format/` | Lectura y escritura de los archivos |
| `formula/` y `handwriting/` | Reconocimiento de fórmulas y de texto en la tablet |
| `platform/` y `settings/` | Archivos, PDF, audio y preferencias |
| `ui/` | Interfaz en Jetpack Compose |
| `app/src/main/cpp/` | Código nativo: PDFium y tree-sitter |
| `dual/` | Programa de Dual para el PC, en Rust |

</details>

## Calidad

Cada pull request y cada cambio en `main` pasan por GitHub Actions:

- **Pruebas**: más de 3.000 pruebas de la app, las del servidor de Dual y Android Lint.
- **Privacidad**: el APK de release no puede tener el permiso `INTERNET` ni ser depurable.
- **Alcance**: avisa si cambian el motor, el formato de archivo, el código nativo o los permisos.
- **Idiomas**: español e inglés deben tener las mismas cadenas y plurales.

Una etiqueta `vX.Y.Z` compila y firma el APK, repite los controles y deja un borrador de release, que se
publica a mano. Lo que un servidor no puede probar, como el S Pen o la fluidez, se prueba en la tablet.

## Contribuir

La [página web](https://pakitoh0.github.io/Atlasweb/) tiene su propio repositorio:
[Atlasweb](https://github.com/Pakitoh0/Atlasweb).

Los fallos y las propuestas van en [Issues](https://github.com/Pakitoh0/Atlasnotes/issues). En un fallo,
indica el modelo de tablet, la versión de Android y los pasos para repetirlo.

Antes de abrir un pull request, pasa en local los mismos controles que la CI:

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk scripts/ci/preflight.sh
```

No se aceptan cambios que añadan telemetría o el permiso `INTERNET`. Los que toquen el motor de escritura
o el formato de archivo deben explicar el motivo y traer sus pruebas.

## Créditos y licencia

AtlasNotes nació como fork de **[XNotes](https://github.com/shardulvs/xnotes-android)**, de Shardul Vikram
Singh. De ahí vienen el motor de tinta, el lienzo y el formato de archivo. Gracias por publicarlo como
código abierto.

Se apoya también en [PDFium](https://pdfium.googlesource.com/pdfium/),
[PdfBox-Android](https://github.com/TomRoush/PdfBox-Android),
[tree-sitter](https://github.com/tree-sitter/tree-sitter),
[ONNX Runtime](https://github.com/microsoft/onnxruntime),
[AndroidSVG](https://github.com/BigBadaboom/androidsvg) y
[commonmark-java](https://github.com/commonmark/commonmark-java), entre otras bibliotecas y fuentes que
conservan sus propias licencias.

© 2026 [Pakitoh0](https://github.com/Pakitoh0). Publicado bajo la [licencia MIT](LICENSE). El código que
procede de XNotes conserva su [aviso MIT original](app/src/main/assets/licenses/xnotes.txt).
