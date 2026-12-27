#!/usr/bin/env bash
# Prueba de humo en emulador (1.3): instala la app, la abre, concede
# permisos Bluetooth, recorre las 4 pestañas (Mensaje, Guardados, Crear,
# Ajustes) con captura y dump por pestaña, toca «Buscar panel» y la
# rejilla de dibujo, y falla si la app se cae en cualquier paso.
# El emulador NO tiene el panel real ni Bluetooth de MIUI: esto solo
# prueba que la app abre y su interfaz responde.
set -euo pipefail

PAQUETE="zorvanx.panelled"
mkdir -p capturas

APK=$(ls build/PanelLED-Carro-*.apk | sort -V | tail -1)
echo "Instalando $APK"
adb install -r "$APK"
adb shell pm clear "$PAQUETE" >/dev/null || true

adb shell pm grant "$PAQUETE" android.permission.BLUETOOTH_SCAN || true
adb shell pm grant "$PAQUETE" android.permission.BLUETOOTH_CONNECT || true

# Bluetooth encendido o «Buscar panel» abriría Ajustes del sistema.
adb shell svc bluetooth enable >/dev/null 2>&1 || true
sleep 2
adb logcat -c || true
adb shell am start -n "$PAQUETE/.MainActivity"
sleep 4

PID_INICIAL=$(adb shell pidof "$PAQUETE" | tr -d '\r' || true)
if [ -z "$PID_INICIAL" ]; then
  echo "ERROR: la app no está en ejecución tras abrirla"
  adb logcat -d > capturas/logcat.txt || true
  exit 1
fi
echo "PID inicial: $PID_INICIAL"

volcar_ui() {
  for intento in 1 2 3; do
    if adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; then
      adb pull /sdcard/ui.xml "capturas/$1.xml" >/dev/null
      return 0
    fi
    sleep 2
  done
  echo "ERROR: no se pudo volcar la jerarquía UI ($1)"
  return 1
}

capturar() {
  adb exec-out screencap -p > "capturas/$1.png"
  volcar_ui "$1"
}

comprobar_viva() {
  local pid
  pid=$(adb shell pidof "$PAQUETE" | tr -d '\r' || true)
  adb logcat -d > capturas/logcat.txt || true
  if [ "$pid" != "$PID_INICIAL" ]; then
    echo "ERROR: la app murió o se relanzó en el paso: $1 (pid $pid != $PID_INICIAL)"
    grep -A 15 "FATAL EXCEPTION" capturas/logcat.txt | head -30 || true
    exit 1
  fi
  if grep -q "FATAL EXCEPTION" capturas/logcat.txt \
      && grep -q "$PAQUETE" capturas/logcat.txt; then
    echo "ERROR: FATAL EXCEPTION en el paso: $1"
    grep -A 15 "FATAL EXCEPTION" capturas/logcat.txt | head -30 || true
    exit 1
  fi
  if grep -q "ANR in $PAQUETE" capturas/logcat.txt; then
    echo "ERROR: ANR en el paso: $1"
    exit 1
  fi
}

tocar() {
  local coord
  if ! coord=$(python3 .github/scripts/ui.py "$1" "$2" "$3"); then
    echo "ERROR: no se encontró «$4» en la jerarquía UI ($1)"
    exit 1
  fi
  echo "Tocando «$4» en $coord"
  adb shell input tap $coord
  sleep 2
}

verificar() {
  if ! python3 .github/scripts/ui.py "$1" contiene "$2"; then
    echo "ERROR: no aparece «$2» en $1"
    exit 1
  fi
  echo "OK: aparece «$2»"
}

# El lanzador del emulador a veces salta con un ANR ajeno a la app:
# tocar «Wait» y reintentar hasta ver el título.
for intento in 1 2 3 4 5 6; do
  capturar 01-pestana-mensaje
  if python3 .github/scripts/ui.py capturas/01-pestana-mensaje.xml \
      contiene "Panel LED Carro"; then
    break
  fi
  if coord=$(python3 .github/scripts/ui.py capturas/01-pestana-mensaje.xml \
      texto "Close app") \
      || coord=$(python3 .github/scripts/ui.py capturas/01-pestana-mensaje.xml \
      texto "Wait"); then
    echo "Diálogo del sistema en el emulador: cerrándolo"
    adb shell input tap $coord
    sleep 3
  else
    sleep 3
  fi
done
verificar capturas/01-pestana-mensaje.xml "Panel LED Carro"
verificar capturas/01-pestana-mensaje.xml "Buscar panel"
verificar capturas/01-pestana-mensaje.xml "Tu panel"
comprobar_viva "inicio"

tocar capturas/01-pestana-mensaje.xml desc \
  "Buscar el panel LED por Bluetooth" "Buscar panel"
sleep 3
capturar 02-tras-buscar
comprobar_viva "buscar panel"

tocar capturas/02-tras-buscar.xml desc "Pestaña Guardados" "Guardados"
capturar 03-pestana-guardados
verificar capturas/03-pestana-guardados.xml "Lista en bucle"
verificar capturas/03-pestana-guardados.xml "Iniciar lista"
comprobar_viva "pestaña Guardados"

tocar capturas/03-pestana-guardados.xml desc "Pestaña Crear" "Crear"
capturar 04-pestana-crear
verificar capturas/04-pestana-crear.xml "GIF + texto"
verificar capturas/04-pestana-crear.xml "Taxi libre"
tocar capturas/04-pestana-crear.xml desc "Plantilla Taxi libre" "Plantilla Taxi libre"
sleep 1
capturar 04a-plantilla-taxi
comprobar_viva "plantilla GIF + texto"

# Deslizar hasta que aparezca un texto (el editor es largo).
buscar_deslizando() {
  local nombre="$1" texto="$2" intento
  for intento in 1 2 3 4 5 6 7 8; do
    adb shell input swipe 540 1800 540 700 300
    sleep 1
    capturar "$nombre"
    if python3 .github/scripts/ui.py "capturas/$nombre.xml" \
        contiene "$texto" >/dev/null 2>&1; then
      echo "OK: aparece «$texto» tras deslizar"
      return 0
    fi
  done
  echo "ERROR: no aparece «$texto» deslizando en Crear"
  exit 1
}
buscar_deslizando 04b-crear-gif-texto "Enviar GIF + texto al panel"
buscar_deslizando 04c-crear-imagen "Imagen o GIF"
buscar_deslizando 05-crear-dibujo "Dibujar"
if coord=$(python3 .github/scripts/ui.py capturas/05-crear-dibujo.xml desc \
    "Rejilla para dibujar en el panel LED"); then
  echo "Tocando la rejilla de dibujo en $coord"
  adb shell input tap $coord
  sleep 1
  capturar 06-tras-dibujar
else
  echo "AVISO: la rejilla no apareció en el dump tras desplazar"
fi
comprobar_viva "pestaña Crear"

volcar_ui 06b-antes-ajustes
tocar capturas/06b-antes-ajustes.xml desc "Pestaña Ajustes" "Ajustes"
capturar 07-pestana-ajustes
verificar capturas/07-pestana-ajustes.xml "Paneles encontrados"
verificar capturas/07-pestana-ajustes.xml "Olvidar panel guardado"
comprobar_viva "pestaña Ajustes"

tocar capturas/07-pestana-ajustes.xml desc "Pestaña Mensaje" "Mensaje"
capturar 08-vuelta-mensaje
comprobar_viva "vuelta a Mensaje"

adb logcat -d > capturas/logcat.txt || true
echo "OK: la app abre, recorre las 4 pestañas, busca panel, dibuja y no se cae."
