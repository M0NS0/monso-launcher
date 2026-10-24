"""
Segunda ronda de «Oye Monso»: reconocimiento con gramática.

«Monso» no está en el vocabulario del modelo, así que la frase se escribe como «oye manso»,
«oye monzón», «oye mons»… Con una gramática que SOLO tenga esas frases, todo lo que empieza
por «oye» acaba pareciéndose a ellas (muchas falsas alarmas). Aquí se prueba a darle también
miles de palabras normales del español para que el reconocedor tenga «otras salidas».
Uso: python3 probar_gramatica.py <carpeta con modelo y voces> <carpeta de salida>
"""
import json
import os
import sys
import time

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
from probar_frase import NEGATIVAS, POSITIVAS, a_pcm, cargar_voces, con_ruido, sintetizar  # noqa: E402

BASE = sys.argv[1]
SALIDA = sys.argv[2] if len(sys.argv) > 2 else "."
RATE = 16000

COTIDIANAS = [
    "¿Qué hora es?",
    "Voy a hacer la compra",
    "Mañana tengo médico a las diez",
    "¿Has visto mis llaves?",
    "Esta noche cenamos fuera",
    "El partido empieza a las nueve",
    "No me acuerdo de su nombre",
    "Hace mucho calor hoy",
    "¿Me pasas la sal?",
    "Llama a tu hermano",
    "Pon la tele",
    "Qué bien huele la comida",
    "Tengo que contestar unos correos",
    "¿Dónde has aparcado?",
    "Hoy ha llovido muchísimo",
    "Vamos a llegar tarde",
    "Me encanta esta canción",
    "¿Quieres un café?",
    "Esta semana trabajo desde casa",
    "Mi madre viene el domingo",
    "Se me ha olvidado el cargador",
    "Oye, ¿tú sabes dónde está el mando?",
    "Oye, pásame eso",
    "Oye, ¿vamos o qué?",
    "Oye, qué bonito",
    "Mira, Monse ya ha llegado",
    "Monzón está en Huesca",
    "El monzón trae lluvias",
    "Es un perro muy manso",
    "Hoy hemos ganado",
]

FRASES = ["oye manso", "oye monzón", "oye mons", "oye monza", "oye mansos", "oye monso"]


def main():
    from vosk import KaldiRecognizer, Model, SetLogLevel
    from wordfreq import top_n_list

    SetLogLevel(-1)
    carpeta = [d for d in sorted(os.listdir(BASE)) if d.startswith("vosk-model-") and os.path.isdir(os.path.join(BASE, d))][0]
    model = Model(os.path.join(BASE, carpeta))
    existe = lambda w: model.vosk_model_find_word(w) >= 0  # noqa: E731

    frases = [f for f in FRASES if all(existe(w) for w in f.split())]
    print("Frases de activación dentro del vocabulario:", frases)
    sueltas = sorted({w for f in frases for w in f.split()})

    configs = {}
    for n in [300, 1500, 5000]:
        comunes = [w for w in top_n_list("es", n) if w.isalpha() and existe(w)]
        configs[f"frases+{n}"] = frases + [w for w in comunes if w not in sueltas] + ["[unk]"]
        configs[f"frases+{n}+sueltas"] = frases + sorted(set(comunes) | set(sueltas)) + ["[unk]"]
    for k, g in configs.items():
        print(f"  {k}: {len(g)} entradas")

    voces = cargar_voces()
    rng = np.random.default_rng(11)
    muestras = []
    for nombre, voz, hablante in voces:
        for texto in POSITIVAS + NEGATIVAS + COTIDIANAS:
            for vel in [0.9, 1.1]:
                try:
                    limpio = sintetizar(voz, hablante, texto, vel)
                except Exception as e:  # noqa: BLE001
                    print("Fallo al sintetizar", nombre, texto, e)
                    continue
                for snr in [None, 10]:
                    muestras.append((nombre, texto, vel, snr, a_pcm(con_ruido(limpio, snr, rng))))
    print("Muestras:", len(muestras))

    resultado = {"frases": frases, "configs": {}}
    for clave, gramatica in configs.items():
        t_crear = time.perf_counter()
        KaldiRecognizer(model, RATE, json.dumps(gramatica, ensure_ascii=False))
        t_crear = time.perf_counter() - t_crear
        filas = []
        cpu = 0.0
        audio = 0.0
        rec = KaldiRecognizer(model, RATE, json.dumps(gramatica, ensure_ascii=False))
        rec.SetWords(True)
        for nombre, texto, vel, snr, pcm in muestras:
            rec.Reset()
            t0 = time.perf_counter()
            trozos = []
            for i in range(0, len(pcm), 3200):
                if rec.AcceptWaveform(pcm[i:i + 3200]):
                    trozos.append(json.loads(rec.Result()))
            trozos.append(json.loads(rec.FinalResult()))
            cpu += time.perf_counter() - t0
            audio += len(pcm) / 2 / RATE
            filas.append({
                "voz": nombre, "texto": texto, "velocidad": vel, "ruido": snr,
                "tipo": "positiva" if texto in POSITIVAS else ("adversaria" if texto in NEGATIVAS else "cotidiana"),
                "mejor": [{"text": t.get("text", ""), "result": t.get("result", [])} for t in trozos if t.get("text")],
            })
        resultado["configs"][clave] = {"crear_s": t_crear, "cpu_por_s": cpu / audio, "filas": filas}

        def dispara(f):
            texto = " ".join(t["text"] for t in f["mejor"])
            return any(fr in texto for fr in frases)

        for tipo in ["positiva", "adversaria", "cotidiana"]:
            fs = [f for f in filas if f["tipo"] == tipo]
            n = sum(dispara(f) for f in fs)
            print(f"{clave:<22} {tipo:<10} {n:>4}/{len(fs)} ({100 * n / max(1, len(fs)):5.1f}%)   crear {t_crear:.2f}s  cpu {cpu / audio:.3f}")
    with open(os.path.join(SALIDA, "gramatica.json"), "w", encoding="utf-8") as f:
        json.dump(resultado, f, ensure_ascii=False)


if __name__ == "__main__":
    main()
