package com.monso.launcher.assistant

/**
 * Corta en frases lo que el modelo va escribiendo, para decir cada una en cuanto está completa sin esperar
 * al resto de la respuesta.
 *
 * [update] recibe todo lo escrito hasta ahora; [onSentence] recibe lo nuevo que ya se puede decir (una o
 * varias frases enteras), una sola vez. Lo que va después de la última frase completa se queda esperando:
 * al acabar, el resto lo dice quien tenga la respuesta entera (ver [spoken]).
 */
class SentenceStream(private val onSentence: (String) -> Unit) {
    /** El principio de la respuesta que ya se ha mandado decir, tal cual se escribió. */
    @Volatile var spoken: String = ""
        private set

    /** Ya no se dice nada más de esta respuesta (no es para leerla en voz alta o ha empezado de nuevo). */
    @Volatile private var off = false

    fun update(text: String) {
        if (off) return
        // Una llamada a una herramienta escrita como texto, código…: no se lee.
        if (CODE.containsMatchIn(text)) {
            off = true
            return
        }
        if (!text.startsWith(spoken)) {
            // Si el modelo ha vuelto a empezar (un reintento) y aún no ha llegado a lo ya dicho, se espera; si
            // escribe otra cosa, lo que queda no se dice por partes.
            if (!spoken.startsWith(text)) off = true
            return
        }
        val end = lastBoundary(text, spoken.length)
        if (end <= spoken.length) return
        val piece = text.substring(spoken.length, end).trim()
        spoken = text.substring(0, end)
        if (piece.any { it.isLetterOrDigit() }) onSentence(piece)
    }

    companion object {
        private val CODE = Regex("[{}]|<\\||\\|>|```")
        /** Abreviaturas tras las que un punto no acaba la frase («p. ej.», «a. m.», «etc.» en mitad…). */
        private val ABBREVIATIONS = setOf("ej", "etc", "sr", "sra", "srta", "dr", "dra", "pag", "pág", "num", "núm", "aprox", "tel", "av", "avda", "vs", "uds", "ud")

        /** Dónde acaba la última frase completa a partir de [from] (lo que sigue al signo ya se ha visto). */
        fun lastBoundary(text: String, from: Int): Int {
            var best = from
            var i = from
            while (i < text.length) {
                val c = text[i]
                if (c == '\n' && i > from) {
                    best = i + 1
                } else if ((c == '.' || c == '!' || c == '?' || c == '…' || c == ':' || c == ';') &&
                    i + 1 < text.length && text[i + 1].isWhitespace() && !(c == '.' && isAbbreviation(text, i))
                ) {
                    // «:» y «;» solo si lo de antes ya es una frase con sentido (no «Nota:»).
                    if ((c != ':' && c != ';') || words(text, best, i) >= 4) best = i + 1
                }
                i++
            }
            return best
        }

        private fun isAbbreviation(text: String, dot: Int): Boolean {
            var start = dot
            while (start > 0 && text[start - 1].isLetter()) start--
            val word = text.substring(start, dot)
            if (word.isEmpty()) return false
            return word.length == 1 || word.lowercase() in ABBREVIATIONS
        }

        private fun words(text: String, from: Int, to: Int): Int =
            text.substring(from, to).split(Regex("\\s+")).count { w -> w.any { it.isLetterOrDigit() } }
    }
}
