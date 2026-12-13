#!/usr/bin/env bash
# Un solo dispositivo USB autorizado. No crea servicios persistentes.
set -euo pipefail
cd "$(dirname "$0")"
serial=${1:?Indica el número de serie USB de la tablet autorizada}
[[ $(adb -s "$serial" get-devpath) == usb:* ]] || { echo "Se necesita una conexión USB."; exit 1; }
bin=target/release/atlasnotes-duald
[[ -x $bin ]] || { echo "Ejecuta cargo build --locked --release"; exit 1; }
socket=localabstract:atlasnotes-dual
adb -s "$serial" reverse --no-rebind "$socket" tcp:8766
cleanup() {
    if adb -s "$serial" reverse --list | awk -v s="$socket" '$2==s && $3=="tcp:8766"{ok=1} END{exit !ok}'; then
        adb -s "$serial" reverse --remove "$socket"
    fi
}
trap cleanup EXIT
trap 'exit 130' INT TERM
"$bin"
