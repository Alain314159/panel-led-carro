#!/usr/bin/env python3
"""Localiza elementos en un dump de uiautomator por texto o descripción.
Uso: ui.py <dump.xml> texto|desc <valor>   -> imprime "x y" del centro
     ui.py <dump.xml> contiene <valor>    -> sale 0 si aparece el texto
"""
import sys
import xml.etree.ElementTree as ET

dump, modo, valor = sys.argv[1], sys.argv[2], sys.argv[3]
raiz = ET.parse(dump).getroot()
for nodo in raiz.iter("node"):
    texto = nodo.get("text", "")
    desc = nodo.get("content-desc", "")
    if modo == "contiene" and (valor in texto or valor in desc):
        sys.exit(0)
    if (modo == "texto" and texto == valor) or (modo == "desc" and desc == valor):
        b = nodo.get("bounds", "")
        nums = [int(n) for n in b.replace("][", ",").strip("[]").split(",")]
        print((nums[0] + nums[2]) // 2, (nums[1] + nums[3]) // 2)
        sys.exit(0)
sys.exit(1)
