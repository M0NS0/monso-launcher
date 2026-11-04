package com.monso.launcher.data.config

/** Accesos a webs: la dirección bien escrita, un nombre a partir de ella y las webs de Google más usadas. */
object WebLinks {
    /** Webs de Google para añadir con un toque. */
    val GOOGLE = listOf(
        "Google" to "https://www.google.com",
        "Gmail" to "https://mail.google.com",
        "Drive" to "https://drive.google.com",
        "Calendar" to "https://calendar.google.com",
        "Classroom" to "https://classroom.google.com",
        "Docs" to "https://docs.google.com",
        "Fotos" to "https://photos.google.com",
        "Traductor" to "https://translate.google.com",
        "Keep" to "https://keep.google.com",
        "Gemini" to "https://gemini.google.com",
    )

    private val VALID = Regex("^https?://[^\\s/?#]+\\.[^\\s/?#]{2,}(?:[/?#].*)?$", RegexOption.IGNORE_CASE)

    /** La dirección lista para abrir («drive.google.com» → «https://drive.google.com»), o null si no parece una web. */
    fun normalize(address: String): String? {
        val a = address.trim().replace(" ", "")
        if (a.isEmpty()) return null
        val url = if (Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE).containsMatchIn(a)) a else "https://$a"
        return url.takeIf { VALID.matches(it) && (it.startsWith("http://", true) || it.startsWith("https://", true)) }
    }

    /** Un nombre corto para la web: «mail.google.com» → «Mail», «es.wikipedia.org/wiki/…» → «Wikipedia». */
    fun nameFor(url: String): String {
        val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').lowercase()
        val parts = host.split('.').filter { it.isNotEmpty() && it != "www" && it != "m" }
        val name = when {
            parts.size >= 3 && parts[parts.size - 2] in setOf("google", "microsoft", "live", "office", "yahoo", "apple") -> parts.first()
            parts.size >= 2 -> parts[parts.size - 2]
            else -> parts.firstOrNull() ?: host
        }
        return name.replaceFirstChar { it.uppercaseChar() }
    }

    /** El dominio, para enseñarlo debajo del nombre. */
    fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/').removePrefix("www.")
}
