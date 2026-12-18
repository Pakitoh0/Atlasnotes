#!/usr/bin/env bash
# Instalación por usuario. Solo admite una tablet ya autorizada por USB.
set -euo pipefail
umask 077
cd "$(dirname "$0")"
adb="$HOME/Android/Sdk/platform-tools/adb"
[[ $("$adb" -d get-devpath) == usb:* ]]
serial=$("$adb" -d get-serialno)
[[ -n "$serial" && "$serial" != unknown ]]
dest="$HOME/.local/share/atlasnotes-dual"
unit="$HOME/.config/systemd/user/atlasnotes-dual.service"
if [[ -e "$dest" || -e "$unit" ]]; then
    echo "Ya hay una configuración de Dual. No se ha sobrescrito." >&2
    exit 1
fi
test -x /usr/bin/chromium
test -x /usr/bin/node
test -x /usr/bin/python3
test -x target/release/atlasnotes-duald
test -f node_modules/playwright-core/package.json
install -d -m 700 "$dest" "$dest/node_modules"
install -m 700 target/release/atlasnotes-duald "$dest/"
install -m 600 auto.py auto.cjs "$dest/"
cp -R node_modules/playwright-core "$dest/node_modules/"
printf '%s\n' "$serial" > "$dest/serial"
mkdir -p "$(dirname "$unit")"
cat > "$unit" <<'UNIT'
[Unit]
Description=AtlasNotes Dual por USB
# Chromium necesita la pantalla: sin sesión gráfica el servicio arranca sin WAYLAND_DISPLAY.
PartOf=graphical-session.target
After=graphical-session.target

[Service]
ExecStart=/usr/bin/python3 %h/.local/share/atlasnotes-dual/auto.py
Restart=on-failure
RestartSec=5
KillMode=mixed
TimeoutStopSec=15
UMask=0077

[Install]
WantedBy=graphical-session.target
UNIT
systemctl --user daemon-reload
systemctl --user enable --now atlasnotes-dual.service
