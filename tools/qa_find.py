"""Centro del primer elemento de un volcado de uiautomator cuyo texto contiene el buscado.
Uso: python3 qa_find.py <texto> <ui.xml>  →  imprime «x y» (o nada si no está)."""
import re
import sys

text, path = sys.argv[1], sys.argv[2]
xml = open(path, encoding="utf-8", errors="ignore").read()
for m in re.finditer(r"<node [^>]*>", xml):
    node = m.group(0)
    t = re.search(r' text="([^"]*)"', node)
    d = re.search(r' content-desc="([^"]*)"', node)
    label = (t.group(1) if t else "") + " " + (d.group(1) if d else "")
    if text.lower() in label.lower():
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.stderr.write("nodo: " + label.strip()[:80] + " " + b.group(0) + "\n")
            break
