package com.monso.launcher.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenGuardsTest {
    @Test
    fun pagos() {
        assertTrue(ScreenGuards.isPaymentText("Pagar 12,99 €"))
        assertTrue(ScreenGuards.isPaymentText("Confirmar pedido"))
        assertTrue(ScreenGuards.isPaymentText("Buy now"))
        assertTrue(ScreenGuards.isPaymentText("Enviar dinero con Bizum"))
        assertFalse(ScreenGuards.isPaymentText("Enviar mensaje"))
        assertFalse(ScreenGuards.isPaymentText("Ver el pedido"))
    }

    @Test
    fun camposYCodigos() {
        assertTrue(ScreenGuards.isSensitiveText("Introduce tu contraseña"))
        assertTrue(ScreenGuards.isSensitiveText("com.app:id/pin"))
        assertTrue(ScreenGuards.isSensitiveText("Código de verificación"))
        assertTrue(ScreenGuards.isSensitiveText("Número de tarjeta"))
        assertFalse(ScreenGuards.isSensitiveText("Escribe un mensaje"))
        assertFalse(ScreenGuards.isSensitiveText("Spinner"))
        assertTrue(ScreenGuards.looksLikeSecret("4821"))
        assertTrue(ScreenGuards.looksLikeSecret(" 12345678 "))
        assertFalse(ScreenGuards.looksLikeSecret("123"))
        assertFalse(ScreenGuards.looksLikeSecret("123456789"))
        assertFalse(ScreenGuards.looksLikeSecret("llego a las 21"))
    }
}
