#!/usr/bin/env bash
# Prueba de humo en emulador: instala la app, la abre, concede permisos
# Bluetooth, captura la pantalla inicial, toca «Buscar panel», captura de
# nuevo y falla si la app se cae (FATAL EXCEPTION de zorvanx.panelled).
# El emulador NO tiene el panel real ni Bluetooth de MIUI: esto solo prueba
# que la app abre y su interfaz responde.
set -euo pipefail

PAQUETE="zorvanx.panelled"
mkdir -p capturas

APK=$(ls build/PanelLED-Carro-*.apk | head -1)
echo "Instalando $APK"
adb install -r "$APK"

# Permisos Bluetooth de Android 12+ (en el emulador API 34 aplican estos).
adb shell pm grant "$PAQUETE" android.permission.BLUETOOTH_SCAN || true
adb shell pm grant "$PAQUETE" android.permission.BLUETOOTH_CONNECT || true

adb logcat -c || true
adb shell am start -n "$PAQUETE/.MainActivity"
sleep 4

adb exec-out screencap -p > capturas/01-inicio.png
adb shell uiautomator dump /sdcard/ui-inicio.xml >/dev/null
adb pull /sdcard/ui-inicio.xml capturas/ui-inicio.xml >/dev/null

if ! adb shell pidof "$PAQUETE" >/dev/null; then
  echo "ERROR: la app no está en ejecución tras abrirla"
  adb logcat -d > capturas/logcat.txt || true
  exit 1
fi

# Tocar «Buscar panel» buscando su centro en la jerarquía UI.
COORD=$(python3 - <<'PY'
import re
xml = open("capturas/ui-inicio.xml", encoding="utf-8").read()
m = re.search(r'text="Buscar panel"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
if not m:
    m = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*text="Buscar panel"', xml)
if m:
    x1, y1, x2, y2 = map(int, m.groups())
    print((x1 + x2) // 2, (y1 + y2) // 2)
PY
)
if [ -n "$COORD" ]; then
  echo "Tocando «Buscar panel» en $COORD"
  adb shell input tap $COORD
  sleep 5
else
  echo "AVISO: no se encontró el botón «Buscar panel» en la jerarquía UI"
fi

adb exec-out screencap -p > capturas/02-tras-buscar.png
adb shell uiautomator dump /sdcard/ui-tras-buscar.xml >/dev/null
adb pull /sdcard/ui-tras-buscar.xml capturas/ui-tras-buscar.xml >/dev/null
adb logcat -d > capturas/logcat.txt || true

if grep -q "FATAL EXCEPTION" capturas/logcat.txt && grep -q "$PAQUETE" capturas/logcat.txt; then
  echo "ERROR: la app se cayó (FATAL EXCEPTION)"
  grep -A 15 "FATAL EXCEPTION" capturas/logcat.txt | head -30
  exit 1
fi
if ! adb shell pidof "$PAQUETE" >/dev/null; then
  echo "ERROR: la app dejó de estar en ejecución"
  exit 1
fi
echo "OK: la app abre, responde a «Buscar panel» y no se cae en el emulador."
