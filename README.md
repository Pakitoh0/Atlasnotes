<div align="center">

# AtlasNotes

**Apuntes a mano en tu tablet. Sin cuenta, sin nube, sin distracciones.**

Cuadernos, pizarras infinitas y PDF para tablets Android con lápiz.
Todo se queda en tu dispositivo: la app no pide permiso de Internet.

<p>
  <a href="https://github.com/Pakitoh0/Atlasnotes/releases/latest"><img src="https://img.shields.io/github/v/release/Pakitoh0/Atlasnotes?style=flat-square&label=versión&color=3b68d9" alt="Última versión" /></a>
  <a href="https://github.com/Pakitoh0/Atlasnotes/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/Pakitoh0/Atlasnotes/ci.yml?branch=main&style=flat-square&label=CI" alt="Estado de la CI" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0 o posterior" />
  <img src="https://img.shields.io/badge/Kotlin-Compose-7f52ff?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin y Jetpack Compose" />
  <img src="https://img.shields.io/badge/permiso%20INTERNET-no-555?style=flat-square" alt="Sin permiso INTERNET" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/licencia-MIT-orange?style=flat-square" alt="Licencia MIT" /></a>
</p>

<img src="docs/screenshots/guia-biblioteca.png" width="92%" alt="Biblioteca de AtlasNotes con carpetas, notas y buscador" />

**[Descargar AtlasNotes.apk](https://github.com/Pakitoh0/Atlasnotes/releases/latest)**

[Funciones](#funciones) · [Instalar](#instalar) · [Privacidad](#privacidad) · [Compilar](#compilar) ·
[Calidad](#calidad) · [Contribuir](#contribuir) · [Créditos y licencia](#créditos-y-licencia)

</div>

---

## Funciones

| | |
|---|---|
| **Escribir** | Pluma de ave, estilográfica, bolígrafo y lápiz de grafito, con trazo continuo, discontinuo o punteado. Subrayador, caligrafía, y goma que muestra su contorno. Cada pluma recuerda su color y tiene tres grosores rápidos. |
| **Pizarra infinita** | Lienzo sin bordes con marcadores de zona, regla, pósits, tablas, figuras y conectores que siguen a los objetos. |
| **Cuadernos** | Páginas rayadas, cuadriculadas, de puntos, Cornell o pentagrama, en vertical u horizontal, y 16 portadas. |
| **PDF** | Abre un PDF, escribe encima y guárdalo. Si lo vuelves a abrir en AtlasNotes, tus trazos siguen siendo editables. |
| **Audio** | Graba la clase mientras escribes. La tinta queda vinculada a la grabación. |
| **Reconocimiento** | En la pizarra: figuras a mano convertidas en figuras limpias, texto manuscrito en español e inglés y fórmulas a LaTeX. Siempre con vista previa antes de aplicar. |
| **Exportar** | Notas y pizarras a PDF, PNG o JPEG. Las pizarras también a PDF repartido en páginas A4, para imprimir. |
| **Organizar** | Carpetas anidadas con color, favoritas, recientes, buscador, papelera y copia de seguridad. |

La barra de herramientas se coloca en cualquiera de los cuatro bordes, y el modo de pantalla completa la
oculta. Tema claro y oscuro. Interfaz en español e inglés, y chino simplificado a medias.

<p align="center">
  <img src="docs/screenshots/guia-portadas.png" width="48%" alt="Selector de portadas de cuaderno" />
  <img src="docs/screenshots/guia-biblioteca-oscuro.png" width="48%" alt="Biblioteca en tema oscuro" />
</p>

<details>
<summary><strong>Qué necesita el reconocimiento de texto y fórmulas</strong></summary>

Funciona en la propia tablet, sin conexión, y solo en dispositivos ARM de 64 bits (casi todas las tablets
actuales). Los modelos no vienen en la app: se descargan aparte y se importan desde **Ajustes**.

- Texto: [`latin_PP-OCRv5_rec_mobile_infer.onnx`](https://huggingface.co/pitapo/rapidocr/blob/main/onnx/PP-OCRv5/rec/latin_PP-OCRv5_rec_mobile_infer.onnx),
  unos 8 MB.
- Fórmulas: [TexTeller ONNX](https://huggingface.co/onnx-community/TexTeller-ONNX), codificador, decodificador
  y `tokenizer.json`, unos 320 MB en total.

Las figuras no necesitan ningún modelo. El reconocimiento se equivoca a veces, sobre todo con tildes y
fórmulas largas, así que revisa la vista previa.

</details>

### Pizarras grandes

Medido en una Samsung SM-X400 (pantalla a 90 Hz), con toda la pizarra a la vista:

| Trazos | Al mover la pizarra |
|---:|---:|
| 25.000 | 91 fps |
| 50.000 | 91 fps |

### Dual: tu nota en el PC (experimental)

Conecta la tablet por USB a un PC con Linux y la nota o pizarra abierta aparece en el ordenador, donde
también puedes dibujar y escribir texto. Si se suelta el cable, tienes 30 segundos para volver a
enchufarlo sin perder la sesión. De momento funciona solo con la versión que compilas tú y con la
depuración USB activada. El programa del PC está en la carpeta `dual/`.

## Instalar

> [!NOTE]
> La versión 1.0.0 está en preparación. Mientras no aparezca en Releases, puedes [compilarla](#compilar).

1. Descarga `AtlasNotes-X.Y.Z.apk` de la [última release](https://github.com/Pakitoh0/Atlasnotes/releases/latest).
2. Ábrelo en la tablet. Android te pedirá permiso para instalar apps de esa fuente la primera vez.
3. Las actualizaciones se instalan encima, sin perder tus notas.

Necesitas Android 8.0 o posterior. Está pensada para tablets con lápiz y probada en una Samsung SM-X400
con S Pen. El reconocimiento de texto y fórmulas solo funciona en tablets ARM de 64 bits.

<details>
<summary><strong>Comprobar que el APK es el original</strong></summary>

Cada release trae `SHA256SUMS.txt` y `release-info.json`, con la huella del APK y la del certificado de
firma. Con el APK y `SHA256SUMS.txt` en la misma carpeta:

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs AtlasNotes-X.Y.Z.apk
```

La huella SHA-256 del certificado debe ser la misma en todas las versiones. Si cambia, no instales.

</details>

### Copia de seguridad

Selecciona tus carpetas en la biblioteca y pulsa **Copia de seguridad…**. Se guarda un archivo
`.atlasnotes` con tus notas tal cual. **Nuevo → Restaurar copia de seguridad…** lo recupera en una carpeta
nueva, sin sobrescribir nada. Los ajustes van aparte, en **Ajustes → Copia de seguridad**.

## Privacidad

- Sin cuenta, anuncios ni telemetría.
- El manifiesto elimina el permiso `INTERNET`, también el que añaden las bibliotecas.
- El micrófono se pide solo la primera vez que grabas audio.
- Tus notas son archivos normales: un ZIP con un JSON y tus imágenes dentro. También se abren los
  archivos `.xnote` y `.xcanvas` de XNotes.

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

## Calidad

Cada cambio en `main` y cada pull request pasan por GitHub Actions:

| Control | Qué comprueba |
|---|---|
| Alcance | Avisa de cambios en el motor, el formato de archivo, el código nativo, los permisos o la propia CI, y bloquea los permisos prohibidos o el borrado de licencias |
| Idiomas | Español e inglés con las mismas cadenas, marcadores y plurales |
| Android | Lint sin errores nuevos, más de 3.000 pruebas JVM y los APK debug y release |
| APK release | Sin permiso `INTERNET`, no depurable, bibliotecas nativas de las tres ABI, avisos de licencias y piezas del reconocimiento intactas tras R8 |
| Dual | Pruebas del servidor en Rust |

Una etiqueta `vX.Y.Z` lanza la release: repite todo eso con el APK firmado, comprueba la firma y deja un
borrador con `AtlasNotes-X.Y.Z.apk` y sus sumas. El borrador se publica a mano.

Lo que no se puede probar en un servidor (S Pen, palma, fluidez y batería) se prueba en una SM-X400 antes de
cada versión.

## Contribuir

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
