#!/usr/bin/env bash
# Ejecutar como usuario normal. Solo --start prepara el acceso USB temporal.
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk}"
export DUAL_LAB_HOST="$PWD/build/dual-lab"
mkdir -p build

build_host() {
    rustc --edition 2021 -Dwarnings host.rs -o "$DUAL_LAB_HOST"
}

find_tablet() {
    local ports=() path
    for path in /sys/bus/usb/devices/*-*; do
        [[ -r "$path/idVendor" && -r "$path/idProduct" ]] || continue
        if [[ $(<"$path/idVendor") == 04e8 && $(<"$path/idProduct") == 6860 ]]; then
            ports+=("${path##*/}")
        fi
    done
    if [[ ${#ports[@]} != 1 ]]; then
        echo "Conecta solo la tablet de prueba (Samsung 04e8:6860). Detectadas: ${#ports[@]}." >&2
        exit 1
    fi
    port=${ports[0]}
    [[ "$port" =~ ^[0-9]+-[0-9]+(\.[0-9]+)*$ ]] || exit 1
    echo "Samsung 04e8:6860 · puerto $port"
}

rules() {
    local pair
    for pair in 04e8:6860 18d1:2d00; do
        printf 'SUBSYSTEM=="usb", ENV{DEVTYPE}=="usb_device", KERNEL=="%s", ATTR{idVendor}=="%s", ATTR{idProduct}=="%s", TAG+="uaccess"\n' \
          "$port" "${pair%:*}" "${pair#*:}"
    done
}

check_debugging() {
    local interface
    for interface in /sys/bus/usb/devices/"$port":*; do
        [[ -r "$interface/bInterfaceClass" && -r "$interface/bInterfaceSubClass" &&
           -r "$interface/bInterfaceProtocol" ]] || continue
        if [[ $(<"$interface/bInterfaceClass") == ff &&
              $(<"$interface/bInterfaceSubClass") == 42 &&
              $(<"$interface/bInterfaceProtocol") == 01 ]]; then
            echo "La tablet aún expone ADB. Desactiva Depuración USB y vuelve a conectar el cable antes de la prueba." >&2
            exit 1
        fi
    done
}

case "${1:---check}" in
    --build)
        build_host
        rustc --edition 2021 -Dwarnings --test host.rs -o build/host-test
        build/host-test
        ../../gradlew -p "$PWD" assembleDebug testDebugUnitTest lintDebug
        ;;
    --rules) find_tablet >&2; rules ;;
    --check|--start)
        find_tablet
        if [[ ${1:-} == --start ]]; then
            check_debugging
            if [[ ! -d /dev/bus/usb ]]; then
                echo "Este entorno no expone /dev/bus/usb. No se ha modificado el sistema." >&2
                exit 1
            fi
            if ((EUID == 0)); then echo 'Ejecuta el laboratorio como usuario normal.' >&2; exit 1; fi
        fi
        build_host
        if [[ ${1:-} == --start ]]; then
            echo "El cambio a AOA interrumpe MTP. Termina las copias y abre el APK de laboratorio mediante el aviso de Android."
            echo "Se habilitará acceso USB para el usuario local activo en el puerto $port hasta reiniciar Linux."
            destination="/run/udev/rules.d/71-atlasnotes-lab-$port.rules"
            if [[ ! -f "$destination" ]] || ! rules | cmp -s - "$destination"; then
                sudo install -d -m 0755 /run/udev/rules.d
                rules | sudo tee "$destination" >/dev/null
                sudo udevadm control --reload-rules
                sudo udevadm trigger --action=add --settle "/sys/bus/usb/devices/$port"
            fi
        fi
        "$DUAL_LAB_HOST" --check "$port"
        if [[ ${1:-} == --start ]]; then exec "$DUAL_LAB_HOST" --start "$port"; fi
        ;;
    *) echo "Uso: $0 [--build|--check|--rules|--start]" >&2; exit 2 ;;
esac
