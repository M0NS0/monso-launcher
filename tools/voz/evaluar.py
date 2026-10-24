"""
Ajusta el detector de «Oye Monso» con las transcripciones del banco de voz.
Uso: python3 evaluar.py transcripciones.json
El detector es el mismo que lleva la app (voice/WakePhrase en Kotlin): si se cambia uno,
hay que cambiar el otro.
"""
import json
import re
import sys
import unicodedata
from collections import Counter, defaultdict


# Lo mismo que voice/WakePhrase en la app (CALL y NAME).
LLAMADA = r"o[yl]?e|oy"
NOMBRE = r"monso|monson|manso|mansos|mons|monsa|monto|marso|monja"


def fonetica(palabra: str) -> str:
    s = unicodedata.normalize("NFD", palabra.lower())
    s = "".join(ch for ch in s if unicodedata.category(ch) != "Mn")
    s = s.replace("ch", "ç").replace("ll", "y").replace("qu", "k")
    s = re.sub(r"c(?=[ei])", "s", s)
    s = s.replace("c", "k").replace("z", "s").replace("v", "b").replace("h", "").replace("x", "ks").replace("w", "u")
    s = re.sub(r"[^a-zç]", "", s)
    s = re.sub(r"(.)\1+", r"\1", s)
    return s


def detector(llamada: str, nombre: str, max_palabras: int = 2, conf_min: float = 0.0):
    llamada_re = re.compile(llamada)
    nombre_re = re.compile(nombre)

    def detecta(palabras, confs=None):
        f = [fonetica(p) for p in palabras]
        for i, w in enumerate(f):
            if not llamada_re.fullmatch(w):
                continue
            for k in range(max_palabras, 0, -1):
                if i + 1 + k > len(f):
                    continue
                junto = "".join(f[i + 1:i + 1 + k])
                if nombre_re.fullmatch(junto):
                    if confs is not None and conf_min > 0:
                        usadas = confs[i:i + 1 + k]
                        if usadas and min(usadas) < conf_min:
                            continue
                    return " ".join(palabras[i + 1 + k:])
        return None

    return detecta


def palabras_de(fila):
    palabras, confs = [], []
    for trozo in fila["mejor"]:
        for w in trozo.get("result", []):
            palabras.append(w["word"])
            confs.append(w.get("conf", 1.0))
        if not trozo.get("result"):
            palabras += trozo["text"].split()
            confs += [1.0] * len(trozo["text"].split())
    return palabras, confs


def alternativas_de(fila):
    salida = []
    for trozo in fila["alternativas"]:
        for alt in trozo:
            if alt.get("text"):
                salida.append(alt["text"].split())
    return salida


def evaluar(nombre, det, filas, usar_alternativas=False, mostrar=False):
    pos = [f for f in filas if f["positiva"]]
    neg = [f for f in filas if not f["positiva"]]

    def dispara(f):
        p, c = palabras_de(f)
        if det(p, c) is not None:
            return True
        if usar_alternativas:
            return any(det(a) is not None for a in alternativas_de(f))
        return False

    aciertos = sum(dispara(f) for f in pos)
    falsas = [f for f in neg if dispara(f)]
    print(f"{nombre:<46} detecta {aciertos:>3}/{len(pos)} ({100 * aciertos / len(pos):4.1f}%)   falsas {len(falsas):>3}/{len(neg)} ({100 * len(falsas) / len(neg):4.1f}%)")
    if mostrar:
        c = Counter(f["texto"] for f in falsas)
        for t, n in c.most_common():
            print(f"      falsa: «{t}» x{n}")
        fallos = defaultdict(list)
        for f in pos:
            if not dispara(f):
                fallos[f["voz"]].append(" ".join(palabras_de(f)[0]))
        for v, l in fallos.items():
            print(f"      fallos {v}: {len(l)}  ej: {l[:4]}")
    return aciertos, len(falsas)


def main():
    filas = json.load(open(sys.argv[1], encoding="utf-8"))
    print(len(filas), "muestras;", sum(f["positiva"] for f in filas), "positivas")
    llamadas = {
        "oye": r"oye",
        "oye|oy|ole": r"o[yl]?e|oy",
        "oye|oy|ole|oie": r"o[yil]?e|oy",
    }
    nombres = {
        "monso|manso|monsa": r"m[oa]ns[oa]s?",
        "+monson": r"m[oa]ns[oa]n?s?",
        "+mons solo": r"m[oa]ns([oa]n?s?)?",
        "+moso": r"m[oa]ns([oa]n?s?)?|mos[oa]",
        "+monstruo": r"m[oa]ns([oa]n?s?)?|mos[oa]|monstruo",
    }
    for ln, l in llamadas.items():
        for nn, n in nombres.items():
            evaluar(f"{ln} + {nn}", detector(l, n), filas)
    print()
    print("Con alternativas del reconocedor:")
    for ln, l in llamadas.items():
        for nn, n in nombres.items():
            evaluar(f"{ln} + {nn}", detector(l, n), filas, usar_alternativas=True)
    print()
    print("Detalle de la combinación elegida (la de la app):")
    elegido = detector(LLAMADA, NOMBRE)
    evaluar("elegido", elegido, filas, mostrar=True)
    evaluar("elegido + alternativas", elegido, filas, usar_alternativas=True, mostrar=True)


if __name__ == "__main__":
    main()
