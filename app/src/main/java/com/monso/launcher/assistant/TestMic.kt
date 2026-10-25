package com.monso.launcher.assistant

import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.InputStream

/**
 * Solo para la prueba de voz en el emulador (versión de depuración): un micrófono que «oye» los archivos que
 * la prueba deja en files/microfono (`*.pcm`: 16 bits, 16 kHz, mono), por orden de nombre, a su velocidad
 * real, y los borra al acabarlos. Entre uno y otro, silencio. Así se prueba la escucha continua entera
 * (reconocedor, conversación y órdenes) sin depender del audio del ordenador.
 */
internal class TestMic(private val dir: File, private val rate: Int) {
    private var input: InputStream? = null
    private var playing: File? = null
    /** Los ya oídos (por si no se pudieran borrar, para no repetirlos). */
    private val done = HashSet<String>()
    private val start = SystemClock.elapsedRealtime()
    private var delivered = 0L
    private var bytes = ByteArray(0)

    /** Llena [frame] con el siguiente trozo (esperando lo que dura, como un micrófono de verdad). */
    fun read(frame: ShortArray): Int {
        val due = start + delivered * 1000 / rate
        val wait = due - SystemClock.elapsedRealtime()
        if (wait > 0) Thread.sleep(wait)
        if (input == null) next()
        if (bytes.size != frame.size * 2) bytes = ByteArray(frame.size * 2)
        var got = 0
        input?.let { s ->
            while (got < bytes.size) {
                val n = s.read(bytes, got, bytes.size - got)
                if (n < 0) break
                got += n
            }
            if (got < bytes.size) finishFile()
        }
        val samples = got / 2
        for (i in 0 until samples) frame[i] = ((bytes[2 * i].toInt() and 0xff) or (bytes[2 * i + 1].toInt() shl 8)).toShort()
        for (i in samples until frame.size) frame[i] = 0
        delivered += frame.size
        return frame.size
    }

    fun close() {
        runCatching { input?.close() }
        input = null
    }

    private fun next() {
        val file = dir.listFiles { f -> f.isFile && f.name.endsWith(".pcm") && f.name !in done }?.minByOrNull { it.name } ?: return
        input = runCatching { file.inputStream().buffered() }.getOrNull() ?: return
        playing = file
        Log.i("MonsoEscucha", "Micrófono de prueba: ${file.name}")
    }

    private fun finishFile() {
        close()
        playing?.let { f ->
            done += f.name
            f.delete()
        }
        playing = null
    }
}
