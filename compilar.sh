#!/usr/bin/env bash
# Compila Panel LED Carro sin Gradle ni dependencias: javac + d8 + aapt2.
# Requiere el entorno local: source ~/workspace/tools/android-env.sh
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${ANDROID_HOME:-}" ] && [ -f "$HOME/workspace/tools/android-env.sh" ]; then
  # shellcheck disable=SC1091
  source "$HOME/workspace/tools/android-env.sh"
fi
if [ -z "${ANDROID_HOME:-}" ]; then
  echo "Falta ANDROID_HOME (SDK de Android). En CI lo pone setup-android." >&2
  exit 1
fi

PLATAFORMA="$ANDROID_HOME/platforms/android-34"
if [ ! -d "$PLATAFORMA" ]; then
  PLATAFORMA=$(ls -d "$ANDROID_HOME"/platforms/android-* | sort -V | tail -1)
fi
HERRAMIENTAS=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
ANDROID_JAR="$PLATAFORMA/android.jar"
echo "Plataforma: $PLATAFORMA"
echo "Build-tools: $HERRAMIENTAS"

rm -rf build/clases build/dex build/res-compilados build/gen
mkdir -p build/clases build/dex build/res-compilados build/gen

# Recursos primero: aapt2 genera R.java (iconos Lucide) para compilar Java.
echo "== Compilando recursos =="
"$HERRAMIENTAS/aapt2" compile --dir app/src/main/res -o build/res-compilados/res.zip
"$HERRAMIENTAS/aapt2" link \
  -o build/panel-sin-firmar.apk \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 \
  --java build/gen \
  build/res-compilados/res.zip

echo "== Compilando Java =="
javac -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d build/clases \
  app/src/main/java/zorvanx/panelled/*.java \
  $(find build/gen -name '*.java')

echo "== Convirtiendo a DEX =="
"$HERRAMIENTAS/d8" --min-api 26 --output build/dex \
  $(find build/clases -name '*.class')

echo "== Metiendo el DEX en el APK =="
(cd build/dex && zip -q ../panel-sin-firmar.apk classes.dex)

echo "== Alineando y firmando =="
"$HERRAMIENTAS/zipalign" -f 4 build/panel-sin-firmar.apk build/panel-alineado.apk

# SIN_FIRMAR=1: deja el APK alineado sin firmar (p. ej. para F-Droid, que
# compila desde el código y firma con su propia clave).
if [ "${SIN_FIRMAR:-}" = "1" ]; then
  cp build/panel-alineado.apk build/PanelLED-Carro-sin-firmar.apk
  ls -l build/PanelLED-Carro-sin-firmar.apk
  echo "APK sin firmar listo: build/PanelLED-Carro-sin-firmar.apk"
  exit 0
fi

CLAVE="clave-firma.jks"
if [ ! -f "$CLAVE" ]; then
  echo "Generando clave de firma local (no subir a ningún repo)"
  keytool -genkeypair -keystore "$CLAVE" -alias panelled \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass panelled-local -keypass panelled-local \
    -dname "CN=zorvanx, O=zorvanx, C=CU" >/dev/null
fi
"$HERRAMIENTAS/apksigner" sign \
  --ks "$CLAVE" --ks-key-alias panelled \
  --ks-pass pass:panelled-local --key-pass pass:panelled-local \
  --out build/PanelLED-Carro-1.4.apk build/panel-alineado.apk

"$HERRAMIENTAS/apksigner" verify --verbose build/PanelLED-Carro-1.4.apk | head -5
ls -l build/PanelLED-Carro-1.4.apk
echo "APK listo: build/PanelLED-Carro-1.4.apk"
