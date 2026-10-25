"""Frases habladas para la prueba de voz en el emulador (QA_PARTE=voz).

Uso: python qa_frases.py voz.onnx carpeta_salida

Sintetiza con Piper cada frase de FRASES en carpeta_salida/<nombre>.wav, con medio segundo de silencio
delante y detrás, para reproducirlas en el micrófono virtual del emulador.
"""
import os
import sys
import wave

FRASES = {
    "alarma": "Pon una alarma a las siete y media.",
    "ajustes": "Abre los ajustes.",
    "google": "Toca Google.",
    "atras": "Atrás.",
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
        print(f"{nombre}: «{texto}» ({segundos:.1f} s)")


if __name__ == "__main__":
    main()
