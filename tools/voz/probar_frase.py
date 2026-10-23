"""
Banco de pruebas de «Oye Monso» con el modelo pequeño de Vosk en español.

Sintetiza frases con varias voces de Piper (a distintas velocidades y con ruido),
las pasa por el reconocedor como lo haría el móvil y cuenta aciertos y falsas alarmas
con cada forma de reconocer. Uso: python3 probar_frase.py <carpeta con modelo y voces>
"""
import glob
import json
import os
import re
import sys
import time
import wave

import numpy as np
from scipy.signal import resample_poly

BASE = sys.argv[1]
RATE = 16000

POSITIVAS = [
    "Oye Monso",
    "Oye, Monso.",
    "¡Oye Monso!",
    "Oye Monso, pon una alarma a las siete",
    "Oye Monso, ¿qué tiempo hace mañana?",
    "Oye Monso, llama a mamá",
]
NEGATIVAS = [
    "Oye, mamá",
    "Oye, ¿cómo estás?",
    "Oye, mira esto",
    "Oye, Montse",
    "Oye, Moisés",
    "Oye, Alfonso",
    "Oye, Ramón",
    "Oye, Manolo",
    "Oiga, perdone",
    "Hoy no puedo",
    "El mono come plátanos",
    "Manso como un cordero",
    "Mañana nos vemos",
    "Monos y osos",
    "Pon la música",
    "Vamos al cine el lunes",
    "No sé, lo miro luego",
    "¿Has visto a Monse?",
    "Mónica, ven aquí",
    "Hay que comprar pan",
]
VELOCIDADES = [0.85, 1.0, 1.2]
RUIDOS = [None, 10]  # relación señal/ruido en dB


def palabras(model, lista):
    find = getattr(model, "vosk_model_find_word", None) or getattr(model, "find_word", None)
    if find is None:
        return {w: None for w in lista}
    return {w: find(w) for w in lista}


def cargar_voces():
    from piper import PiperVoice

    voces = []
    for onnx in sorted(glob.glob(os.path.join(BASE, "*.onnx"))):
        try:
            voz = PiperVoice.load(onnx)
        except Exception as e:  # noqa: BLE001
            print("No se ha podido cargar la voz", onnx, e)
            continue
        hablantes = max(1, int(getattr(voz.config, "num_speakers", 1) or 1))
        for h in range(min(hablantes, 2)):
            voces.append((os.path.basename(onnx)[:-5] + (f"#{h}" if hablantes > 1 else ""), voz, h if hablantes > 1 else None))
    return voces


def sintetizar(voz, hablante, texto, velocidad):
    import io

    from piper import SynthesisConfig

    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        voz.synthesize_wav(texto, w, syn_config=SynthesisConfig(length_scale=velocidad, speaker_id=hablante))
    buf.seek(0)
    with wave.open(buf, "rb") as r:
        rate = r.getframerate()
        data = np.frombuffer(r.readframes(r.getnframes()), dtype=np.int16).astype(np.float32)
    if rate != RATE:
        from math import gcd

        g = gcd(RATE, rate)
        data = resample_poly(data, RATE // g, rate // g)
    # Medio segundo de silencio antes y después, como al hablarle al móvil.
    pad = np.zeros(RATE // 2, dtype=np.float32)
    return np.concatenate([pad, data, pad])


def con_ruido(audio, snr, rng):
    if snr is None:
        return audio
    p = np.mean(audio ** 2) + 1e-9
    ruido = rng.normal(0, np.sqrt(p / (10 ** (snr / 10))), size=audio.shape)
    return audio + ruido


def a_pcm(audio):
    return np.clip(audio, -32768, 32767).astype(np.int16).tobytes()


def reconocer(model, pcm, gramatica):
    from vosk import KaldiRecognizer

    rec = KaldiRecognizer(model, RATE, json.dumps(gramatica, ensure_ascii=False)) if gramatica else KaldiRecognizer(model, RATE)
    rec.SetWords(True)
    textos = []
    confs = []
    chunk = 3200  # 0,1 s
    t0 = time.perf_counter()
    for i in range(0, len(pcm), chunk):
        if rec.AcceptWaveform(pcm[i:i + chunk]):
            r = json.loads(rec.Result())
            if r.get("text"):
                textos.append(r["text"])
                confs += [(w["word"], round(w.get("conf", 0), 2)) for w in r.get("result", [])]
    r = json.loads(rec.FinalResult())
    if r.get("text"):
        textos.append(r["text"])
        confs += [(w["word"], round(w.get("conf", 0), 2)) for w in r.get("result", [])]
    return " | ".join(textos), confs, time.perf_counter() - t0


def detecta(texto, confs, umbral, patron):
    if not re.search(patron, texto):
        return False
    # Confianza mínima de las palabras de la frase.
    claves = [c for w, c in confs if re.fullmatch(r"oye|monso|manso|monzo|monzón|mozo", w)]
    return bool(claves) and min(claves) >= umbral


def main():
    from vosk import Model, SetLogLevel

    SetLogLevel(-1)
    carpeta = [d for d in glob.glob(os.path.join(BASE, "vosk-model-*")) if os.path.isdir(d)][0]
    print("Modelo:", carpeta)
    for raiz, _, ficheros in os.walk(carpeta):
        for f in ficheros:
            p = os.path.join(raiz, f)
            print(f"  {os.path.relpath(p, carpeta)}  {os.path.getsize(p) // 1024} KB")
    model = Model(carpeta)
    vocab = palabras(model, ["oye", "monso", "manso", "monzo", "monzón", "mozo", "montse", "monse", "hey", "ey", "oiga"])
    print("Vocabulario (id o -1 si no está):", vocab)

    tiene = lambda w: (vocab.get(w) or -1) >= 0  # noqa: E731
    alternativas = [w for w in ["monso", "manso", "monzo"] if tiene(w)]
    configs = {}
    if tiene("monso"):
        configs["gramatica_monso"] = (["oye monso", "[unk]"], r"\boye monso\b")
    if alternativas:
        configs["gramatica_alternativas"] = ([f"oye {w}" for w in alternativas] + ["[unk]"], r"\boye (" + "|".join(alternativas) + r")\b")
        configs["gramatica_suelta"] = (["oye", *alternativas, "[unk]"], r"\boye (" + "|".join(alternativas) + r")\b")
    configs["libre"] = (None, r"\boye (monso|manso|monzo|monzón|mozo|mon so)\b")

    voces = cargar_voces()
    print("Voces:", [n for n, _, _ in voces])
    rng = np.random.default_rng(7)
    muestras = []
    for nombre, voz, hablante in voces:
        for texto in POSITIVAS + NEGATIVAS:
            for vel in VELOCIDADES:
                try:
                    limpio = sintetizar(voz, hablante, texto, vel)
                except Exception as e:  # noqa: BLE001
                    print("Fallo al sintetizar", nombre, texto, e)
                    continue
                for snr in RUIDOS:
                    muestras.append((nombre, texto, vel, snr, texto in POSITIVAS, a_pcm(con_ruido(limpio, snr, rng))))
    print("Muestras:", len(muestras))

    for clave, (gram, patron) in configs.items():
        print()
        print("=" * 70)
        print("Configuración:", clave, json.dumps(gram, ensure_ascii=False) if gram else "(sin gramática)")
        segundos_audio = 0.0
        segundos_cpu = 0.0
        resultados = []
        for nombre, texto, vel, snr, positiva, pcm in muestras:
            rec_texto, confs, t = reconocer(model, pcm, gram)
            segundos_audio += len(pcm) / 2 / RATE
            segundos_cpu += t
            resultados.append((nombre, texto, vel, snr, positiva, rec_texto, confs))
        print(f"Coste: {segundos_cpu / segundos_audio:.3f} s de CPU por segundo de audio")
        for umbral in [0.0, 0.5, 0.7, 0.8, 0.9, 0.95]:
            pos = [r for r in resultados if r[4]]
            neg = [r for r in resultados if not r[4]]
            aciertos = sum(detecta(r[5], r[6], umbral, patron) for r in pos)
            falsas = sum(detecta(r[5], r[6], umbral, patron) for r in neg)
            print(f"  umbral {umbral:.2f}: detecta {aciertos}/{len(pos)} ({100 * aciertos / max(1, len(pos)):.0f}%)  falsas alarmas {falsas}/{len(neg)}")
        print("  Falsas alarmas con umbral 0.7:")
        for r in resultados:
            if not r[4] and detecta(r[5], r[6], 0.7, patron):
                print(f"    {r[0]} v{r[2]} snr{r[3]}: «{r[1]}» -> «{r[5]}» {r[6]}")
        print("  Fallos con umbral 0.7 (solo sin ruido):")
        for r in resultados:
            if r[4] and r[3] is None and not detecta(r[5], r[6], 0.7, patron):
                print(f"    {r[0]} v{r[2]}: «{r[1]}» -> «{r[5]}» {r[6]}")
        print("  Ejemplos:")
        for r in resultados[:: max(1, len(resultados) // 25)]:
            print(f"    {r[0]} v{r[2]} snr{r[3]}: «{r[1]}» -> «{r[5]}»")


if __name__ == "__main__":
    main()
