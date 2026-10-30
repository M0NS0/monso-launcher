"""Frases habladas para la prueba de voz en el emulador (QA_PARTE=voz).

Uso: python qa_frases.py voz.onnx carpeta_salida

Sintetiza con Piper cada frase de FRASES en carpeta_salida/<nombre>.wav, con medio segundo de silencio
delante y detrás, y también en <nombre>.pcm (16 bits, 16 kHz, mono, sin cabecera): el formato del micrófono
de prueba de la versión de depuración de Monso (TestMic), al que la prueba se las pasa como archivos.
"""
import os
import sys
import wave

import numpy as np

RATE = 16000

FRASES = {
    "alarma": "Pon una alarma a las siete y media.",
    "despertador": "¿Me pones el despertador a las ocho y cuarto?",
    "laura": "Llama a Laura.",
    "ninguno": "Ninguna, déjalo.",
    "ajustes": "Abre los ajustes.",
    "google": "Toca Google.",
    "atras": "Vuelve atrás.",
    "linterna": "Enciende la linterna.",
    "gracias": "Muchas gracias.",
}


def main():
    from piper import PiperVoice, SynthesisConfig

    onnx, salida = sys.argv[1], sys.argv[2]
    voz = PiperVoice.load(onnx)
    os.makedirs(salida, exist_ok=True)
    for nombre, texto in FRASES.items():
        ruta = os.path.join(salida, nombre + ".wav")
        tmp = ruta + ".tmp"
        with wave.open(tmp, "wb") as w:
            voz.synthesize_wav(texto, w, syn_config=SynthesisConfig(length_scale=1.0))
        with wave.open(tmp, "rb") as r:
            params = r.getparams()
            datos = r.readframes(r.getnframes())
        silencio = b"\x00" * (params.sampwidth * params.nchannels * (params.framerate // 2))
        with wave.open(ruta, "wb") as w:
            w.setparams(params)
            w.writeframes(silencio + datos + silencio)
        os.remove(tmp)
        segundos = (len(datos) // (params.sampwidth * params.nchannels)) / params.framerate + 1.0
        # Lo mismo a 16 kHz para el micrófono de prueba (interpolación lineal: de sobra para reconocer voz).
        audio = np.frombuffer(silencio + datos + silencio, dtype=np.int16).astype(np.float32)
        if params.nchannels > 1:
            audio = audio.reshape(-1, params.nchannels).mean(axis=1)
        n = int(len(audio) * RATE / params.framerate)
        t = np.arange(n) * (params.framerate / RATE)
        pcm = np.interp(t, np.arange(len(audio)), audio).clip(-32768, 32767).astype("<i2")
        with open(os.path.join(salida, nombre + ".pcm"), "wb") as f:
            f.write(pcm.tobytes())
        print(f"{nombre}: «{texto}» ({segundos:.1f} s)")


if __name__ == "__main__":
    main()
