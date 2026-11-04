package com.monso.launcher.data.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebLinksTest {
    @Test
    fun direcciones() {
        assertEquals("https://drive.google.com", WebLinks.normalize("drive.google.com"))
        assertEquals("https://drive.google.com", WebLinks.normalize("  drive.google.com "))
        assertEquals("http://intranet.local/x", WebLinks.normalize("http://intranet.local/x"))
        assertEquals("https://es.wikipedia.org/wiki/Madrid", WebLinks.normalize("es.wikipedia.org/wiki/Madrid"))
        assertNull(WebLinks.normalize("hola"))
        assertNull(WebLinks.normalize(""))
        assertNull(WebLinks.normalize("ftp://algo.com"))
    }

    @Test
    fun nombres() {
        assertEquals("Mail", WebLinks.nameFor("https://mail.google.com"))
        assertEquals("Google", WebLinks.nameFor("https://www.google.com"))
        assertEquals("Wikipedia", WebLinks.nameFor("https://es.wikipedia.org/wiki/Madrid"))
        assertEquals("Elpais", WebLinks.nameFor("https://elpais.com"))
        assertEquals("es.wikipedia.org", WebLinks.hostOf("https://es.wikipedia.org/wiki/Madrid"))
    }
}
