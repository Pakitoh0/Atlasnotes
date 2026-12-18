#!/usr/bin/env bash
# Dual Lab MIDI. Ejecutar como usuario normal. No instala nada ni pide sudo.
set -euo pipefail
cd "$(dirname "$0")"
OUT="$PWD/../build/midi"
mkdir -p "$OUT"
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk}"

linux() { rustc --edition 2021 -O -Dwarnings main.rs -o "$OUT/dual-midi"; }
windows() {
    rustc --edition 2021 -O -Dwarnings --target x86_64-pc-windows-gnu \
        -C linker=x86_64-w64-mingw32-gcc main.rs -o "$OUT/dual-midi.exe"
}
wine_wrapper() {
    printf '#!/bin/sh\nexec wine "%s" "$@" 2>/dev/null\n' "$OUT/dual-midi.exe" > "$OUT/dual-midi-wine"
    chmod +x "$OUT/dual-midi-wine"
}

case "${1:---test}" in
    --test)
        rustc --edition 2021 -Dwarnings --test main.rs -o "$OUT/midi-test" && "$OUT/midi-test"
        linux
        DUAL_MIDI_HOST="$OUT/dual-midi" ../../../gradlew -p "$PWD/.." --no-daemon testDebugUnitTest --tests '*MidiTest*' --rerun
        ;;
    --windows) windows; wine_wrapper; echo "$OUT/dual-midi.exe" ;;
    --wine-pipes)
        # Mismo test JVM que en Linux, pero contra el .exe de Windows ejecutado con Wine.
        DUAL_MIDI_HOST="$OUT/dual-midi-wine" ../../../gradlew -p "$PWD/.." --no-daemon testDebugUnitTest --tests '*MidiTest*' --rerun
        ;;
    --wine-sim)
        # Bucle por «Midi Through» de ALSA: winmm de Wine → secuenciador ALSA → winmm de Wine.
        wine "$OUT/dual-midi.exe" --list
        wine "$OUT/dual-midi.exe" --sim "${2:-Through}"
        ;;
    --start) linux; exec "$OUT/dual-midi" --start "${2:-}" ;;
    *) echo "Uso: $0 [--test|--windows|--wine-pipes|--wine-sim [NOMBRE]|--start [PUERTO]]" >&2; exit 2 ;;
esac
