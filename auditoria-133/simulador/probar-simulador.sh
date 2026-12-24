#!/usr/bin/env bash
# Compila y corre el simulador del panel (Java puro, sin Android).
# Usa el Protocolo.java y Fuente.java REALES de la app, sin modificarlos.
# Uso: ./probar-simulador.sh [--traza]
set -euo pipefail
cd "$(dirname "$0")"

if [ -x "$HOME/workspace/tools/jdk21/bin/javac" ]; then
  JAVAC="$HOME/workspace/tools/jdk21/bin/javac"
  JAVA="$HOME/workspace/tools/jdk21/bin/java"
else
  JAVAC=javac
  JAVA=java
fi

APP_SRC="../../app/src/main/java/zorvanx/panelled"
mkdir -p build
"$JAVAC" -encoding UTF-8 -d build \
  "$APP_SRC/Protocolo.java" \
  "$APP_SRC/Fuente.java" \
  src/zorvanx/panelled/Planificador.java \
  src/zorvanx/panelled/PanelSimulado.java \
  src/zorvanx/panelled/MaquinaConexion.java \
  src/zorvanx/panelled/SimuladorTest.java

"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 \
  -cp build zorvanx.panelled.SimuladorTest "$@"
