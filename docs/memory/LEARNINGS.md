# Aprendizajes verificados

- **Medir fotogramas del lienzo:** `dumpsys gfxinfo` da 0 fotogramas porque el lienzo pinta con GLES en un `SurfaceView`. Usar `dumpsys SurfaceFlinger --latency '<capa SurfaceView ...(BLAST)#N>'` (nombre exacto sacado de `--list`); guarda solo los últimos ~128 fotogramas.
- **ADB con Carpeta segura:** `pm list packages` sin `--user 0` falla con `SecurityException ... user 150`.
- **Gradle 8.13 con JDK 27:** no funciona; compilar con `JAVA_HOME=/usr/lib/jvm/java-21-openjdk`.
- **Toques ADB en el lienzo:** con «dibujar con el dedo» desactivado (por defecto) un `input swipe` hace paneo, no un trazo.
- **`@string/selected` pisa un string privado de Compose** (descripción «seleccionado» de TalkBack). Traducirlo de forma genérica («Seleccionado») y marcarlo con `tools:override="true"`, o lint añade un aviso `PrivateResource`.
- **Automatizar toques en la tablet:** esperar a que termine la transición antes del siguiente `input tap`. Un toque durante una transición cayó en otra pantalla y cambió un ajuste (preset de color).
- **Idioma por app desde ADB:** `cmd locale get-app-locales <pkg>` / `cmd locale set-app-locales <pkg> --locales ""` (vacío = sistema).
- **Probar trazos sin S Pen:** `adb shell input stylus swipe x1 y1 x2 y2 ms` dibuja en el lienzo (el dedo solo desplaza). Verificado en la SM-X400. No mide presión ni palma.
- **Compose `semantics { selected = … }`** fuera de `Role.Tab` se expone como `checkable/checked` (lo que ve `uiautomator dump`). Ponerlo solo en botones con estado, o TalkBack dirá «no marcado» en acciones simples.
- **`$GITHUB_ENV`** no admite comentarios: cargar ficheros `.env` con `grep -E '^[A-Z_]+='`.
