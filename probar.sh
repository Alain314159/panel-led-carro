#!/usr/bin/env bash
# Corre las pruebas unitarias (protocolo contra vectores de pypixelcolor,
# mensajes guardados y matriz de la vista previa) en la JVM, sin panel.
# Funciona en local y en CI: si no hay JUnit a mano, lo descarga de Maven.
set -euo pipefail
cd "$(dirname "$0")"
if [ -z "${JAVA_HOME:-}" ] && [ -f "$HOME/workspace/tools/android-env.sh" ]; then
  # shellcheck disable=SC1091
  source "$HOME/workspace/tools/android-env.sh"
fi
JUNIT="${JUNIT_JAR:-$HOME/workspace/tools/junit-console.jar}"
if [ ! -f "$JUNIT" ]; then
  JUNIT="build/junit-console.jar"
  if [ ! -f "$JUNIT" ]; then
    mkdir -p build
    echo "Descargando JUnit Console 1.10.2 de Maven Central…"
    curl -fsSL -o "$JUNIT" \
      "https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.10.2/junit-platform-console-standalone-1.10.2.jar"
  fi
fi
rm -rf build/test-classes
mkdir -p build/test-classes
javac -encoding UTF-8 -cp "$JUNIT" \
  -d build/test-classes \
  app/src/main/java/zorvanx/panelled/Protocolo.java \
  app/src/main/java/zorvanx/panelled/Fuente.java \
  app/src/main/java/zorvanx/panelled/Mensajes.java \
  app/src/main/java/zorvanx/panelled/MatrizTexto.java \
  app/src/main/java/zorvanx/panelled/ListaReproduccion.java \
  app/src/main/java/zorvanx/panelled/Dibujo.java \
  app/src/main/java/zorvanx/panelled/ImagenPanel.java \
  app/src/main/java/zorvanx/panelled/CodificadorGif.java \
  app/src/main/java/zorvanx/panelled/CompositorGifTexto.java \
  app/src/main/java/zorvanx/panelled/Animaciones.java \
  app/src/main/java/zorvanx/panelled/ListaMixta.java \
  app/src/main/java/zorvanx/panelled/Plantillas.java \
  app/src/test/java/zorvanx/panelled/*.java
# Todo el paquete de tests: ninguno se queda fuera en silencio.
java -jar "$JUNIT" execute \
  --class-path build/test-classes \
  --select-package zorvanx.panelled
