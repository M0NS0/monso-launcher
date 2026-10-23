"""
Banco de pruebas de «Oye Monso» con el modelo pequeño de Vosk en español.

Sintetiza frases con varias voces de Piper (a dos velocidades y con y sin ruido),
las pasa por el reconocedor libre (sin gramática) como hará el móvil y guarda todas las
transcripciones en transcripciones.json, para ajustar fuera el detector de la frase.
Uso: python3 probar_frase.py <carpeta con modelo y voces> <carpeta de salida>
"""
import glob
import io
import json
import os
import sys
import time
import wave
from math import gcd

import numpy as np
from scipy.signal import resample_poly

BASE = sys.argv[1]
SALIDA = sys.argv[2] if len(sys.argv) > 2 else "."
RATE = 16000

POSITIVAS = [
    "Oye Monso",
    "Oye, Monso.",
    "¡Oye Monso!",
    "Eh, oye Monso",
    "Oye Monso, pon una alarma a las siete",
    "Oye Monso, ¿qué tiempo hace mañana?",
    "Oye Monso, llama a mamá",
    "Oye Monso, abre WhatsApp",
    "Oye Monso, ¿qué hora es?",
    "Oye Monso, para la música",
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
    "Oye, mozo",
    "Oye, Mónica",
    "Oye, más alto",
    "Oye, más o menos",
    "Oye, ¿me mandas eso?",
    "Oye, monstruo",
    "Oye, Moncho",
    "Oye, Manu",
    "Oye, ¿son las dos ya?",
    "Oye, Mon, ¿vienes?",
    "Oye, mamá, ¿me oyes?",
    "Oye, ¿y mañana qué?",
    "Oye, ¿Montse sabe algo?",
    "Hoy hemos ido al cine",
    "Hoy en Monzón hace frío",
    "Hoy mismo lo hago",
    "Hoy hemos comido paella",
    "Hombre, Alfonso",
    "Joe, menudo día",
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
VELOCIDADES = [0.9, 1.1]
RUIDOS = [None, 10]  # relación señal/ruido en dB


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
    from piper import SynthesisConfig

    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        voz.synthesize_wav(texto, w, syn_config=SynthesisConfig(length_scale=velocidad, speaker_id=hablante))
    buf.seek(0)
    with wave.open(buf, "rb") as r:
        rate = r.getframerate()
        data = np.frombuffer(r.readframes(r.getnframes()), dtype=np.int16).astype(np.float32)
    if rate != RATE:
        g = gcd(RATE, rate)
        data = resample_poly(data, RATE // g, rate // g)
    pad = np.zeros(RATE // 2, dtype=np.float32)
    return np.concatenate([pad, data, pad])


def con_ruido(audio, snr, rng):
    if snr is None:
        return audio
    p = np.mean(audio ** 2) + 1e-9
    return audio + rng.normal(0, np.sqrt(p / (10 ** (snr / 10))), size=audio.shape)


def a_pcm(audio):
    return np.clip(audio, -32768, 32767).astype(np.int16).tobytes()


def reconocer(model, pcm, alternativas):
    from vosk import KaldiRecognizer

    rec = KaldiRecognizer(model, RATE)
    if alternativas:
        rec.SetMaxAlternatives(alternativas)
    else:
        rec.SetWords(True)
    trozos = []
    for i in range(0, len(pcm), 3200):
        if rec.AcceptWaveform(pcm[i:i + 3200]):
            trozos.append(json.loads(rec.Result()))
    trozos.append(json.loads(rec.FinalResult()))
    return trozos


def main():
    from vosk import Model, SetLogLevel

    SetLogLevel(-1)
    carpeta = [d for d in glob.glob(os.path.join(BASE, "vosk-model-*")) if os.path.isdir(d)][0]
    model = Model(carpeta)
    voces = cargar_voces()
    print("Voces:", [n for n, _, _ in voces])
    rng = np.random.default_rng(7)
    filas = []
    t0 = time.perf_counter()
    segundos = 0.0
    for nombre, voz, hablante in voces:
        for texto in POSITIVAS + NEGATIVAS:
            for vel in VELOCIDADES:
                try:
                    limpio = sintetizar(voz, hablante, texto, vel)
                except Exception as e:  # noqa: BLE001
                    print("Fallo al sintetizar", nombre, texto, e)
                    continue
                for snr in RUIDOS:
                    pcm = a_pcm(con_ruido(limpio, snr, rng))
                    segundos += len(pcm) / 2 / RATE
                    mejor = reconocer(model, pcm, 0)
                    alternativas = reconocer(model, pcm, 5)
                    filas.append({
                        "voz": nombre,
                        "texto": texto,
                        "velocidad": vel,
                        "ruido": snr,
                        "positiva": texto in POSITIVAS,
                        "mejor": [{"text": t.get("text", ""), "result": t.get("result", [])} for t in mejor if t.get("text")],
                        "alternativas": [t.get("alternatives", []) for t in alternativas],
                    })
    print(f"{len(filas)} muestras, {segundos:.0f} s de audio, {time.perf_counter() - t0:.0f} s en total")
    with open(os.path.join(SALIDA, "transcripciones.json"), "w", encoding="utf-8") as f:
        json.dump(filas, f, ensure_ascii=False)
    for fila in filas[:: max(1, len(filas) // 40)]:
        print(f"  {fila['voz']} v{fila['velocidad']} r{fila['ruido']}: «{fila['texto']}» -> «{' | '.join(t['text'] for t in fila['mejor'])}»")


if __name__ == "__main__":
    main()
