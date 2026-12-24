#!/usr/bin/env python3
"""Genera Fuente.java con los glifos de puntos que produce pypixelcolor.

Usa las funciones reales de pypixelcolor (char_to_hex + inversión de bits)
con su fuente GNU Unifont (SIL OFL 1.1), para que los paquetes de esta app
sean byte a byte iguales a los de pypixelcolor para el mismo texto.

Uso:  python3 herramientas/generar_fuente.py
Requiere el clon en referencias/pypixelcolor y Pillow. Sin BLE: se crea un
sustituto vacío de 'bleak' porque pypixelcolor lo importa al cargar.
"""
import os
import sys
import types

RAIZ = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(RAIZ, "referencias", "pypixelcolor", "src"))

# Sustituto de bleak (solo se importa, no se usa para generar la fuente)
bleak = types.ModuleType("bleak")
bleak.BleakClient = object
bleak.BleakScanner = object
backends = types.ModuleType("bleak.backends")
device = types.ModuleType("bleak.backends.device")
device.BLEDevice = object
sys.modules.update({"bleak": bleak, "bleak.backends": backends,
                    "bleak.backends.device": device})

from pypixelcolor.commands.send_text.image_processing import char_to_hex
from pypixelcolor.commands.send_text.encoding import _logic_reverse_bits_order_bytes
from pypixelcolor.commands.send_text.models import RenderContext
from pypixelcolor.lib.font_config import UNIFONT_PATH

CARACTERES = (
    " !\"#$%&'()*+,-./0123456789:;<=>?@"
    "ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`"
    "abcdefghijklmnopqrstuvwxyz{|}~"
    "¡¿ÁÉÍÓÚÜÑáéíóúüñ€°·←→↑↓♥★●■▲▼"
)


def tabla(altura):
    ctx = RenderContext(char_height=altura, font_path=UNIFONT_PATH,
                        font_size=altura, font_offset=(0, 0),
                        pixel_threshold=128)
    entradas = []
    for c in CARACTERES:
        datos, ancho = char_to_hex(c, ctx)
        datos = _logic_reverse_bits_order_bytes(datos)
        entradas.append((c, ancho, datos.hex()))
    return entradas


def java_char(c):
    if c == "'":
        return "'\\''"
    if c == "\\":
        return "'\\\\'"
    return "'" + c + "'"


def main():
    lineas = [
        "package zorvanx.panelled;",
        "",
        "import java.util.HashMap;",
        "import java.util.Map;",
        "",
        "/**",
        " * Glifos de puntos generados con herramientas/generar_fuente.py usando",
        " * las funciones de pypixelcolor (MIT) y GNU Unifont (SIL OFL 1.1).",
        " * Cada valor es el bitmap ya listo para el paquete: filas de arriba",
        " * abajo, bits invertidos por byte, igual que en pypixelcolor.",
        " */",
        "final class Fuente {",
        "    static final class Glifo {",
        "        final int ancho;",
        "        final byte[] datos;",
        "        Glifo(int ancho, byte[] datos) { this.ancho = ancho; this.datos = datos; }",
        "    }",
        "",
        "    static final Map<Character, Glifo> ALTO_16 = new HashMap<>();",
        "    static final Map<Character, Glifo> ALTO_32 = new HashMap<>();",
        "",
        "    private static byte[] hex(String s) {",
        "        byte[] b = new byte[s.length() / 2];",
        "        for (int i = 0; i < b.length; i++) {",
        "            b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);",
        "        }",
        "        return b;",
        "    }",
        "",
        "    static {",
    ]
    for altura, nombre in ((16, "ALTO_16"), (32, "ALTO_32")):
        for c, ancho, datos in tabla(altura):
            lineas.append(
                f'        {nombre}.put({java_char(c)}, new Glifo({ancho}, hex("{datos}")));'
            )
    lineas += ["    }", "", "    private Fuente() {}", "}", ""]
    destino = os.path.join(
        RAIZ, "app/src/main/java/zorvanx/panelled/Fuente.java")
    with open(destino, "w", encoding="utf-8") as f:
        f.write("\n".join(lineas))
    print("Escrito", destino)


if __name__ == "__main__":
    main()
