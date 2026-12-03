# AtlasNotes 0.1.0 — Origin / UI Refresh

> Plan inicial de implementación · Fase 1 · 3 de diciembre de 2026
> Agente de desarrollo: Claude Code. Plataforma: Android nativo. Base: XNotes.

## 0. Cómo utilizar este documento

Este plan gobierna exclusivamente la primera versión de AtlasNotes. Es autónomo: puede utilizarse sobre un checkout local de XNotes aunque todavía no se haya instalado el Starter Kit documental anterior.

Si ya existe documentación de AtlasNotes, este plan prevalece para la fase 1 en cuanto a alcance, tecnología, flujo de trabajo y prioridades. No sobrescribir ni borrar el plan maestro anterior: archivar sus objetivos futuros y actualizar sus instrucciones activas para evitar contradicciones. El plan completo de producto no es una lista de tareas de esta fase.

**Fuente única de código de aplicación:** https://github.com/shardulvs/xnotes-android. No importar código de Folio ni fusionar otros proyectos. Las referencias visuales son únicamente inspiración. Se conservan las dependencias actuales de XNotes mientras no exista una necesidad justificada.

**Hecho aportado por el propietario:** XNotes ya ha sido compilado y probado satisfactoriamente en una Samsung Galaxy Tab S10 Lite. El propietario prefiere su interfaz y su forma de integrar herramientas. La revisión local exacta, el commit probado, la configuración de compilación y los benchmarks cuantitativos no están todavía registrados. No convertir esa valoración subjetiva en una medición objetiva.

## 1. Objetivo de producto

Entregar una versión independiente e instalable de XNotes llamada **AtlasNotes 0.1.0**, con una identidad visual propia, español e inglés, bolígrafos fáciles de reconocer y una experiencia de uso más clara en tablet, preservando la estructura funcional que ya convence al propietario.

### 1.1 Prioridades

1. No empeorar la escritura ni comprometer los apuntes.
2. Hacer reconocibles las herramientas de escritura, incluso sin leer sus etiquetas.
3. Ofrecer español e inglés de forma nativa y coherente.
4. Renovar la barra de herramientas, la biblioteca y los ajustes sin alterar su lógica.
5. Mantener el proyecto entendible, reversible y recuperable entre sesiones de Claude.

### 1.2 Alcance de 0.1.0

| ID | Entrega | Prioridad |
|---|---|---|
| AN1-01 | Auditoría del checkout, compilación y baseline | P0 |
| AN1-02 | Fork local, identidad, instalación independiente | P0 |
| AN1-03 | Internacionalización ES/EN y selector de idioma | P0 |
| AN1-04 | Iconografía clara y ajustes de escritura | P0 |
| AN1-05 | Barra de herramientas y editor: renovación inicial | P0 |
| AN1-06 | Biblioteca, ajustes, tema claro/oscuro y accesibilidad | P1 |
| AN1-07 | CI básica, validación física y APK 0.1.0 | P0 |

P0 es obligatorio para la entrega. P1 se incluye como renovación inicial, pero el alcance visual puede reducirse si amenaza la estabilidad. No confundir esta renovación con el rediseño completo de todas las pantallas previsto para 0.2.

### 1.3 Fuera de alcance

- Sustituir el motor de tinta, OpenGL ES, JNI, C/C++, algoritmos o procesamiento del S Pen.
- Cambiar el formato `.xnote`, persistencia, autosave, sistema de archivos o exportaciones existentes.
- Introducir Room, Hilt, Jetpack Ink, un segundo motor, nuevos módulos Gradle o dependencias por preferencia teórica.
- Añadir post-it nuevos, reconocimiento matemático, IA, indexación por regiones o modo examen si no están ya presentes. Las 27 funcionalidades del plan maestro son objetivos futuros.
- Eliminar cuadernos tradicionales o funcionalidad compartida, aunque el producto a largo plazo sea una pizarra infinita. En 0.1 conservar la funcionalidad; priorizar visualmente el lienzo infinito si puede hacerse sin regresiones.
- Activar telemetría, sincronización, backend, publicación remota, firma con claves privadas o runners propios.
- Reestructurar masivamente paquetes o clases. Solo extracción de componentes visuales pequeños y comprobados.

## 2. Stack y arquitectura de fase 1

| Capa | Decisión |
|---|---|
| Aplicación | Kotlin y Jetpack Compose existentes |
| Diseño | Material 3 actual, identidad propia inspirada en One UI |
| Renderizado | Motor original de XNotes, sin cambios |
| Recursos | Android string resources, vectores XML / iconos Compose existentes |
| Idioma | Recursos `values`, `values-es` y APIs de locales de Android cuando sean compatibles |
| Datos | Persistencia y formato `.xnote` actuales |
| Build | Gradle Wrapper, AGP, JDK, SDK, NDK y CMake del checkout probado |
| Control de versiones | Git local con historial original |
| Calidad | Tests existentes, Android Lint, compilación, ADB, CI mínima opcional |
| Agente | Claude Code como único responsable técnico y documental |

No fijar versiones de dependencias a partir de documentación antigua. El checkout local es la fuente de verdad. No actualizar versiones de Gradle o plugins como parte del branding.

### Límites entre capas

```text
UI Compose + recursos + tema        ← cambios permitidos
         │
Estado y acciones existentes       ← adaptaciones visuales mínimas, con pruebas
         │
Motor de escritura / renderizado   ← protegido
         │
Persistencia y formato .xnote       ← protegido
```

La UI puede observar y enviar acciones usando contratos existentes. No debe reimplementar reglas de grosor, presión, suavizado, borrado o serialización. No introducir estado Compose que se actualice por cada muestra del lápiz para alimentar paneles estáticos.

## 3. AN1-01 — Auditoría, compilación y referencia inicial (2–4 h, junto a preparación)

### 3.1 Inventario no destructivo

Desde el checkout que el propietario probó:

```bash
git status --short
git rev-parse HEAD
git branch --show-current
git remote -v
java -version
./gradlew --version
adb devices -l
```

No enviar rutas personales, números de serie, contenido de apuntes ni credenciales a servicios externos. No cambiar el checkout original ni descartar cambios locales. Si hay cambios no confirmados que forman parte de la versión probada, documentarlos y obtener autorización para preservarlos antes de crear la copia.

Identificar módulos, variantes, `applicationId`, namespace, actividades, rutas de datos, proveedores de contenido, permisos, dependencias, configuración de firma, NDK/CMake y tareas Gradle disponibles. Consultar `./gradlew projects` y `./gradlew tasks --all` cuando el entorno esté preparado.

### 3.2 Mapa de código

Rutas candidatas observadas en la investigación previa del repositorio público, no garantizadas para el checkout local:

- `app/src/main/java/com/xnotes/ui/Toolbar.kt`
- `app/src/main/java/com/xnotes/EditorActivity.kt`
- paquetes `ui/theme/` y `ui/icons/` bajo el namespace de la aplicación
- `app/src/main/res/values/strings.xml`
- recursos `ic_stroke_regular`, `ic_stroke_dashed`, `ic_stroke_calligraphy`, `ic_stroke_speed`, `ic_stroke_taper`, `ic_stroke_highlighter`
- `app/src/main/AndroidManifest.xml`

Localizar el editor infinito y comprobar si comparte la misma barra o tiene otra implementación. Localizar también ajustes de bolígrafos, biblioteca, ajustes generales, diálogos, accesibilidad y rutas de idioma. Registrar rutas, símbolos, callers y dependencias reales en `docs/phase-1/SOURCE_MAP.md`.

### 3.3 Baseline

Compilar la versión sin cambios con la tarea que corresponda a la variante ya probada. Como ejemplo, si existe `:app:assembleDebug`:

```bash
./gradlew :app:assembleDebug
```

Con la tablet autorizada, registrar APK (tamaño, SHA-256, commit, variante), versión Android/One UI, modo de refresco observado, condiciones de ensayo, PSS en reposo y editor, arranque y fluidez en una pizarra de prueba. Utilizar fixtures sintéticos sin apuntes personales. Guardar resultados en `docs/phase-1/BASELINE.md` y marcar explícitamente las métricas no disponibles. No comparar debug contra release.

Pruebas físicas de referencia: escritura rápida y lenta, presión, botón lateral, apoyo de palma, desplazamiento y zoom, cambio de herramienta, PDF y guardado/reapertura. Si no se puede medir latencia física, registrar evaluación subjetiva por separado.

**Gate G1:** checkout identificado y compilación original reproducida. Si falla, resolver la causa antes de modificar UI. Si falta tablet, se puede preparar documentación, pero la referencia física permanece pendiente.

## 4. AN1-02 — Fork e identidad (2–4 h)

### 4.1 Copia independiente

Con el propietario y desde un directorio que contenga el repositorio original limpio y confirmado, ejemplo de procedimiento local (adaptar las rutas reales):

```bash
git clone --no-hardlinks ./xnotes-android ./AtlasNotes
cd AtlasNotes
git remote rename origin local-source
git remote add upstream https://github.com/shardulvs/xnotes-android.git
git switch -c atlasnotes/phase-1
git tag atlasnotes-origin
```

Si las ramas/remotes/tags ya existen, inspeccionarlos, no recrearlos a ciegas. El clon local no copia cambios sin commit, `local.properties`, cachés ni otros archivos ignorados. Configurar el SDK local si se necesita; no versionar sus rutas. No ejecutar `git push`. No utilizar comandos destructivos ni borrar el original.

### 4.2 Identidad

- Nombre mostrado: AtlasNotes; versión objetivo: 0.1.0; `applicationId` propuesto: `local.atlasnotes.app` (comprobar que no colisiona).
- Mantener namespace y paquetes internos originales si no hay motivo técnico para cambiarlos. Verificar los nombres de clases JNI, proveedores, permisos personalizados, autoridades, deep links, rutas de archivos y referencias al applicationId anterior.
- Crear icono adaptativo propio y recursos de launcher con contraste adecuado; añadir marca a la pantalla de información, sin copiar logotipos de Samsung o Goodnotes.
- Mantener archivos de licencia MIT, copyright y atribuciones del proyecto original, y revisar avisos de dependencias. No borrar referencias legales al renombrar recursos. Registrar commit original y procedencia.
- No asumir que cambiar `applicationId` aísla almacenamiento compartido: comprobar rutas y permisos, usar carpeta de pruebas independiente. No migrar automáticamente los apuntes de XNotes.

**Gate G2:** ambas apps pueden coexistir, AtlasNotes abre una pizarra y escribe/guarda/reabre sin tocar datos de XNotes; APK de prueba instalado con autorización del propietario.

## 5. AN1-03 — Español e inglés (4–8 h)

### 5.1 Estrategia

Inglés como recurso base y español como traducción (`values-es`). Opción predeterminada: idioma del sistema si es compatible; posibilidad de elegir Español o English desde ajustes. Si no existe un idioma soportado, recurrir al inglés. No traducir el contenido escrito por el usuario.

```text
app/src/main/res/
├── values/strings.xml
├── values-es/strings.xml
└── xml/locales_config.xml   # si se usa declaración manual de locales
```

Comprobar primero si el proyecto ya dispone de recursos traducidos, AppCompat o un mecanismo de locales. En Android 13+ evaluar `LocaleManager` y configuración declarativa de locales; evitar duplicar la declaración si AGP la genera automáticamente. Para Android anterior, evaluar el mecanismo existente o compatibilidad AndroidX con el tipo real de Activity. No llamar APIs de AppCompat suponiendo que recrean correctamente una `ComponentActivity` sin verificar. Si hace falta una dependencia nueva, justificarla y pedir aprobación antes de añadirla.

### 5.2 Trabajo

1. Inventariar recursos traducibles y textos visibles incrustados en Kotlin, XML, diálogos, menús, toasts y descripciones accesibles. Buscar también textos provenientes del editor infinito y otros componentes compartidos.
2. Extraer textos visibles a recursos, usar `stringResource`/`getString` según corresponda. No traducir claves internas, extensiones, comandos, nombres de rutas o identificadores.
3. Traducir de forma natural al español de España, con terminología constante. Conservar `%1$s`, `%2$d`, plurales, escapes, etiquetas XML y recursos `translatable=false`. Validar formatos, no hacer reemplazo global de texto.
4. Integrar selector de idioma en ajustes. Conservar preferencia tras reinicio y no entrar en bucle de recreación de Activity. Resolver antes cualquier riesgo de pérdida de trazos activos; si el editor está abierto, completar guardado usando su lógica existente antes de aplicar el cambio.
5. Revisar textos cortados en botones, menús, diálogos y barras, sobre todo en vertical, pantalla dividida y tamaños de fuente grandes.

### Glosario inicial

| Inglés | Español |
|---|---|
| Infinite canvas | Lienzo infinito |
| Pen | Bolígrafo |
| Calligraphy | Pluma caligráfica |
| Dashed | Trazo discontinuo |
| Speed | Trazo según velocidad (validar comportamiento) |
| Taper | Trazo afilado (validar comportamiento) |
| Highlighter | Subrayador |
| Eraser | Borrador |
| Lasso | Lazo de selección |
| Stroke width | Grosor del trazo |
| Opacity | Opacidad |
| Undo / Redo | Deshacer / Rehacer |
| Library | Biblioteca |
| Settings | Ajustes |
| Fit to screen | Ajustar a pantalla |

El glosario es provisional: los nombres de las herramientas deben corresponder al comportamiento real, no inventar tipos de pinceles. No llamar lápiz a una variante de tinta si el motor no simula lápiz.

**Gate G3:** paridad de claves traducibles y placeholders, compilación y lint sin nuevos errores de traducción; navegación principal en ambos idiomas, reinicio y cambio de idioma sin pérdida de contenido; lista de excepciones justificadas si existen strings externos no traducibles.

## 6. AN1-04 — Bolígrafos y panel de escritura (4–8 h)

### 6.1 Diseño funcional

Prioridad principal del propietario: los bolígrafos actuales se ven raros y cuesta reconocerlos. Rediseñar sus representaciones, no sus algoritmos.

| Herramienta actual a verificar | Propuesta visual |
|---|---|
| Regular | Bolígrafo de punta redonda + muestra uniforme |
| Dashed | Punta sencilla + muestra discontinua |
| Calligraphy | Plumín de caligrafía + muestra de ancho variable |
| Speed | Punta + muestra de variación del grosor según comportamiento real |
| Taper | Punta afilada + muestra de extremos afinados |
| Highlighter | Punta biselada + banda translúcida |
| Eraser | Borrador distinguible de los bolígrafos |

Dibujar vectores originales, con siluetas consistentes y sin texturas raster pesadas. Priorizar contraste, forma y muestra del trazo, no solo el color. Mantener los IDs de herramientas, valores y mapeos existentes. Revisar iconos en ambas barras, favoritos, diálogos y cualquier menú donde se repitan.

### 6.2 Panel de ajustes

- Herramienta activa clara, etiqueta localizada y color visible.
- Controles de grosor/opacidad solo si la herramienta ya los soporta; respetar límites, unidades, persistencia y callbacks originales.
- Vista previa del trazo mediante un renderizador existente seguro y acotado si puede reutilizarse sin afectar al documento. Si no, muestra estática marcada como ilustrativa; nunca duplicar el motor de tinta ni presentarla como una reproducción exacta.
- Reutilizar la lógica de favoritos y colores existente; no cambiar el esquema de persistencia.
- Tap para seleccionar; interacción secundaria solo según comportamiento actual o tras validar un cambio de UX. No alterar el botón lateral del S Pen ni los gestos del lienzo.
- Preparar hit targets de al menos 48 dp donde sea viable, descripciones accesibles y estado seleccionado semántico. Evitar depender exclusivamente de colores para transmitir estado.

**Gate G4:** cada icono se corresponde con la herramienta real; seleccionar, cambiar color/grosor/opacidad y volver a abrir la app conserva el comportamiento anterior. Con el mismo fixture y configuración, no cambian los parámetros de tinta ni la salida almacenada por un cambio visual.

## 7. AN1-05 / AN1-06 — Renovación visual inicial (5–12 h)

### 7.1 Mini sistema de diseño

Crear `docs/phase-1/DESIGN.md` con capturas antes/después, paleta, tamaños, tipografía del sistema, estados, radios y espaciados. Usar recursos y tokens Material 3 existentes o ampliarlos de forma localizada. Propuesta inicial: azul sobrio como acento, superficies neutras, contraste correcto en claro/oscuro. El propietario validará el acento y los bocetos antes de extenderlos por toda la app.

Referencias de experiencia: Samsung Notes para escritura, Goodnotes para claridad de herramientas y Freeform para el lienzo. No copiar recursos, logotipos ni pantallas literalmente.

### 7.2 Editor y toolbar (P0)

Conservar la disposición funcional y las posiciones configurables que existan en XNotes. Agrupar visualmente escritura, selección, acciones y navegación; mantener al alcance los controles usados con frecuencia. Señalar la herramienta activa mediante contraste y contorno, no solo color. Mostrar colores favoritos y tamaños de forma clara si ya están disponibles.

Evitar que menús flotantes intercepten eventos fuera de sus límites, overlays permanentes, sombras costosas, animaciones continuas o recomposición de toda la pantalla por cada evento del S Pen. Conservar tamaño útil del lienzo y accesos existentes.

### 7.3 Biblioteca, ajustes, accesibilidad (P1)

Renovar jerarquía visual de biblioteca, tarjetas, carpetas y ajustes; sin cambiar navegación, rutas, permisos ni datos. Mantener búsqueda, opciones de organización y funcionalidades existentes. Agrupar ajustes relacionados con escritura, idioma y apariencia sin perder entradas anteriores. Tema claro/oscuro con iconos legibles; mantener configuración de fondo de la pizarra separada del tema si el código lo permite.

### 7.4 Validación de diseño

- Tablet horizontal y vertical, pantalla dividida y diferentes tamaños de texto.
- Español e inglés, tema claro y oscuro.
- Accesibilidad: contraste, etiquetas TalkBack, foco, tamaños táctiles y selección no dependiente del color.
- Menús, toolbar y paneles sin recortes, solapamientos ni pérdida involuntaria de espacio útil.
- El propietario compara capturas y usa el S Pen antes de aceptar cambios visuales de mayor alcance.

**Gate G5:** interfaz aprobada por el propietario, sin pérdida de acciones existentes ni cambios innecesarios a código protegido. Si falta aprobación estética, registrar propuesta y no declarar el diseño aceptado.

## 8. AN1-07 — CI, pruebas y APK (3–7 h)

### 8.1 CI mínima

Si existe el Starter Kit 2.1, conservar su infraestructura avanzada como referencia, pero activar únicamente la parte aplicable al checkout. Si no existe, preparar un workflow mínimo con checkout, JDK compatible, configuración SDK/NDK/CMake real, Gradle Wrapper y tareas verificadas. No crear un repositorio remoto ni publicar el código para activar Actions. En un proyecto exclusivamente local, ejecutar las mismas tareas desde terminal.

Ejemplo de tareas, solo tras comprobar que existen:

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

No asumir que hay tests existentes ni usar una ejecución con cero tests como prueba funcional. Registrar cobertura y tareas ausentes. Si el lint heredado falla, documentar baseline y evitar nuevos errores; no desactivarlo globalmente. No suprimir fallos para declarar éxito. Añadir comprobaciones de recursos y traducciones donde sea viable, sin introducir una infraestructura desproporcionada.

### 8.2 Matriz de aceptación

| Prueba | Criterio | Método |
|---|---|---|
| Instalación paralela | XNotes y AtlasNotes independientes | ADB y tablet |
| Creación y apertura | Pizarra nueva, guardar, cerrar y reabrir | Física |
| Compatibilidad `.xnote` | Importar y exportar una copia de fixture; no corromper original | Comparación de contenido y reapertura |
| Idioma | ES/EN, reinicio, cambio seguro, sin placeholders rotos | Tests + física |
| Escritura | Presión, palm rejection, botón, borrador y lazo | S Pen físico |
| Herramientas | Cada icono activa tipo correcto; colores, grosores y favoritos | Física / UI test si existe |
| Navegación | Pan, zoom, orientación, pantalla dividida | Física |
| Persistencia | Deshacer/rehacer, autosave, recreación y cierre normal | Física / automatización |
| PDF | Importación, anotación y exportación sin regresiones | Fixture local |
| Tema | Claro/oscuro, ES/EN, textos grandes, contraste | Capturas + revisión |
| Rendimiento | Comparación con baseline equivalente | ADB/Perfetto si disponible |
| Privacidad | No introducir conexión, permisos o telemetría nuevos | Diff/manifest |

No sustituir las pruebas de presión y palma por taps ADB. Una prueba física pendiente se etiqueta `PENDIENTE`, no `PASS`.

### 8.3 Presupuesto de rendimiento de fase 1

| Indicador | Objetivo provisional |
|---|---|
| FPS / frame timing | Sin regresión material frente a XNotes en condiciones equivalentes |
| Latencia S Pen | No empeorar perceptiblemente; medición objetiva si se dispone de método válido |
| RAM PSS | Aumento objetivo ≤ 5 % en escenarios comparables |
| APK | Aumento objetivo < 5 MB en misma variante/ABI |
| Pérdida de trazos confirmados | 0 en pruebas |
| Motor y persistencia | Sin modificaciones funcionales |
| Dependencias | Idealmente 0 nuevas |

Medir varias repeticiones, anotar temperatura, refresco, estado de batería, variante, fixture y condiciones. Distinguir FPS, frametime y latencia física. Si una diferencia está dentro del ruido, repetir antes de bloquear o aprobar. No prometer 90 FPS ni fijar la RAM absoluta antes de medir. Los escenarios de 10.000/100.000 trazos y el CI de escalabilidad completo pertenecen a fases posteriores; aquí basta una prueba representativa y reproducible si existe un fixture viable.

### 8.4 Entrega

Generar APK de prueba instalable con la configuración local aprobada. Registrar commit exacto, variante, tamaño, SHA-256, notas de cambios, informe de pruebas y pendientes. No incluir claves, `local.properties` ni datos personales. No publicar. El propietario debe autorizar cualquier distribución o configuración de firma de release.

**Gate G6 / Definition of Done:** G1–G5 superados, compilación satisfactoria, P0 completos, pruebas críticas físicas realizadas, ausencia de regresiones críticas y documentación/memoria actualizadas. Si falta una prueba obligatoria, entregar como candidato de prueba, no como 0.1.0 estable. Etiquetar `atlasnotes-v0.1.0` solo tras aceptación.

## 9. Metodología de Claude Code y memoria persistente

No se necesita ningún agente adicional. Claude es responsable de auditar, planificar, implementar, probar, revisar su propio diff y actualizar el estado. Puede utilizar herramientas locales disponibles con permiso, pero no instalar dependencias, configurar servicios, publicar, borrar datos ni modificar repositorios originales sin autorización.

### 9.1 Documentos mínimos

Si existen, reutilizar estos archivos sin borrar historial; si no existen, crearlos al iniciar AN1-01:

```text
AtlasNotes/
├── plan.md                     # este documento o referencia a él
├── CLAUDE.md                   # instrucciones breves de trabajo
└── docs/
    ├── STATUS.md               # fase, tarea, gates y siguiente paso
    ├── phase-1/
    │   ├── SOURCE_MAP.md
    │   ├── BASELINE.md
    │   ├── DESIGN.md
    │   └── TEST_REPORT.md
    ├── TECHNICAL_DEBT.md
    └── memory/
        ├── MEMORY.md            # decisiones y hechos estables
        ├── HANDOFF.md           # estado exacto y próxima acción
        ├── LEARNINGS.md         # errores y soluciones verificadas
        └── SESSIONS.md          # historial breve
```

Mantener `CLAUDE.md` breve (idealmente 60–100 líneas) y apuntar al plan y a la memoria en lugar de duplicarlos. No introducir servicios adicionales de memoria. El protocolo es manual y verificable; no depende de que una función interna de memoria de Claude esté habilitada. Si los archivos están en Git, versionar documentación útil sin credenciales ni datos del dispositivo identificables.

### 9.2 Inicio de cada sesión

1. Leer `CLAUDE.md`, `STATUS.md`, `MEMORY.md` y `HANDOFF.md` si existen.
2. Consultar únicamente la tarea y la sección correspondiente del plan, y el mapa de código relevante. Evitar releer el repositorio entero sin necesidad.
3. Comprobar `git status --short`, rama y último commit. No sobrescribir cambios ajenos.
4. Comunicar objetivo, archivos previstos, prueba y criterio de aceptación. Resolver primero bloqueos del gate anterior.

### 9.3 Ciclo por tarea

```text
Inspeccionar → plan pequeño → implementar → compilar/probar
             → revisar diff → corregir → documentar → integrar
```

Cambios pequeños y separados (branding, traducción, iconografía, editor, biblioteca, CI). No mezclar refactorización de motor y UI. Si el cambio afecta una zona protegida, detenerlo y proponer una alternativa o un ADR para autorización. No crear abstracciones sin un problema concreto. No afirmar que una tarea está completada por el mero hecho de generar código.

Ejemplos de commits, solo cuando esté autorizado a realizar commits:

```text
docs: record xnotes source map and baseline
feat: add independent atlasnotes branding
feat: add spanish resources and language preference
design: clarify writing tool icons
design: refresh editor toolbar
design: improve library and settings surfaces
test: record phase one regression checks
```

### 9.4 Cierre y reanudación

Actualizar `STATUS.md` con estado de tareas (`TODO`, `DOING`, `BLOCKED`, `DONE`), `HANDOFF.md` con rama/commit, archivos modificados, tests ejecutados, pendientes y próxima acción exacta. Añadir a `MEMORY.md` solo hechos estables y decisiones; a `LEARNINGS.md` únicamente soluciones verificadas; a `SESSIONS.md` un resumen breve por sesión. Al compactarse el contexto, guardar el handoff antes de continuar si es posible.

Plantilla de handoff:

```markdown
# Handoff
- Fecha / sesión:
- Rama y commit:
- Tarea y estado:
- Cambios realizados:
- Pruebas ejecutadas / resultado:
- Pruebas físicas pendientes:
- Bloqueos y deuda:
- Próxima acción concreta:
- Archivos a consultar:
```

### 9.5 Control de deuda

Registrar ID, origen (heredada/nueva), problema, impacto, evidencia, riesgo, solución propuesta y prioridad. Bloquear pérdida de datos, fallos de instalación, regresiones de escritura y problemas de privacidad. No corregir toda la deuda heredada durante esta fase: priorizar lo que afecte al alcance. Revisar diffs por dependencias nuevas, recursos duplicados, strings hardcodeados, modificaciones al motor y cambios de licencia.

## 10. Cronograma orientativo y puntos de parada

| Bloque | Esfuerzo | Resultado |
|---|---:|---|
| AN1-01 | 2–4 h | Baseline y mapa de código |
| AN1-02 | 2–4 h | Fork instalable |
| AN1-03 | 4–8 h | Bilingüe |
| AN1-04 | 4–8 h | Bolígrafos claros |
| AN1-05/06 | 5–12 h | Renovación inicial |
| AN1-07 | 3–7 h | Validación y APK |
| **Total** | **20–43 h** | **Candidato a AtlasNotes 0.1.0** |

Horas de esfuerzo humano asistido por Claude, incluyendo revisión y pruebas; no tiempo garantizado de ejecución de un agente. Si la traducción está más dispersa, falla la compilación, o la localización anterior a Android 13 exige cambios relevantes, recalcular. A 8 horas de dedicación diaria: aproximadamente 3–6 jornadas. No avanzar a costa de la estabilidad para cumplir la estimación.

Entregas incrementales: primero fork de identidad (0.0.1 interno); después idioma (0.0.2); después bolígrafos y toolbar (0.0.3); finalmente candidato 0.1.0. Estos números son propuestas de hitos locales; no es necesario distribuir cada uno.

## 11. Prompt de arranque para Claude Code

```text
Lee este plan.md completo. Vamos a iniciar la fase 1 de AtlasNotes (Origin / UI Refresh).

Trabajamos exclusivamente sobre XNotes como código base, ya compilado y probado satisfactoriamente en mi Samsung Galaxy Tab S10 Lite. Mi entorno es Omarchy. Tú eres el único agente del proyecto.

Comienza por AN1-01. Localiza el checkout existente, comprueba su estado Git y configuración, identifica el commit probado y las tareas Gradle. No modifiques el original. Genera el mapa de código y establece una referencia de compilación y rendimiento sin inventar mediciones.

Después avanza en el orden de los gates: fork local independiente, identidad AtlasNotes, español e inglés, iconos de bolígrafos más claros, panel de escritura, toolbar, biblioteca y ajustes. Conserva la experiencia de XNotes que ya funciona.

No incorpores código de otros proyectos ni sustituyas el motor de escritura, OpenGL, C/C++, JNI, persistencia o formato .xnote. No introduzcas dependencias nuevas ni refactorizaciones masivas sin una justificación y mi autorización.

No publiques nada, no configures firma privada ni borres datos. Pide autorización cuando necesites acciones físicas, cambios sensibles o decisiones visuales relevantes.

Implementa cambios pequeños, ejecuta las pruebas disponibles, revisa el diff, y actualiza STATUS.md, MEMORY.md y HANDOFF.md. Diferencia resultados reales de objetivos y pruebas pendientes. Si hay documentos anteriores contradictorios, conserva su historial y actualiza únicamente las instrucciones activas para esta fase.

En esta primera sesión limítate a AN1-01. Preséntame el mapa real de XNotes, el resultado de compilación, las pruebas disponibles y la propuesta de siguiente tarea antes de hacer el branding.
```

## 12. Referencias y límites de investigación

- XNotes: https://github.com/shardulvs/xnotes-android
- Recursos de texto del upstream: https://github.com/shardulvs/xnotes-android/blob/master/app/src/main/res/values/strings.xml
- Barra de herramientas del upstream: https://github.com/shardulvs/xnotes-android/blob/master/app/src/main/java/com/xnotes/ui/Toolbar.kt
- Idiomas por aplicación en Android: https://developer.android.com/guide/topics/resources/app-languages
- Localización de Android: https://developer.android.com/guide/topics/resources/localization
- Accesibilidad Compose: https://developer.android.com/develop/ui/compose/accessibility

Las rutas públicas son puntos de entrada de la investigación anterior, no una auditoría nueva del checkout local. Este documento es un plan, no código Android implementado, ni resultados de compilación, pruebas o benchmarks. El propietario decidirá la identidad visual final y autorizará cualquier cambio que afecte a datos o publicación.
