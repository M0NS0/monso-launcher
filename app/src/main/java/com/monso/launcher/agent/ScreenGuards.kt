package com.monso.launcher.agent

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Los límites de Monso al usar otras apps, comunes al agente de pantalla y al puente de Muse:
 * se para ante un pago y no escribe contraseñas, códigos ni datos de tarjetas.
 * (Las apps protegidas se miran con [com.monso.launcher.data.AppGraph.isProtected].)
 */
object ScreenGuards {
    const val PAY_STOP = "He llegado hasta el pago y me he parado: los pagos los confirmas tú."
    const val SENSITIVE_STOP = "Me he parado: ese campo pide una contraseña, un código o datos de pago, y eso lo escribes tú."
    const val SECRET_STOP = "Me he parado: no escribo contraseñas ni códigos de verificación."

    private val PAY = Regex(
        "\\b(pagar|pago|comprar|compra ahora|confirmar (el )?pedido|realizar (el )?pedido|tramitar (el )?pedido|finalizar (la )?compra|" +
            "suscribirme|suscribirse|pay|buy now|checkout|place order|subscribe|bizum|transferir|enviar dinero)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val SENSITIVE = Regex(
        "contraseña|password|passwd|\\bpin\\b|código|codigo|\\bcode\\b|otp|cvv|cvc|tarjeta|card number|iban",
        RegexOption.IGNORE_CASE,
    )
    private val SECRET = Regex("^\\d{4,8}$")

    /** Si un texto suena a botón de pagar, comprar o suscribirse. */
    fun isPaymentText(text: CharSequence): Boolean = PAY.containsMatchIn(text)

    /** Si lo que describe un campo (texto, pista, id) suena a contraseña, código o tarjeta. */
    fun isSensitiveText(about: CharSequence): Boolean = SENSITIVE.containsMatchIn(about)

    /** Un texto de 4 a 8 cifras parece un PIN o un código de verificación. */
    fun looksLikeSecret(text: String): Boolean = SECRET.matches(text.trim())

    /** Los textos de un elemento y de sus hijos (hasta tres niveles). */
    fun texts(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        fun add(n: AccessibilityNodeInfo, depth: Int) {
            n.text?.let { sb.append(it).append(' ') }
            n.contentDescription?.let { sb.append(it).append(' ') }
            if (depth < 3) for (i in 0 until n.childCount) n.getChild(i)?.let { add(it, depth + 1) }
        }
        add(node, 0)
        return sb.toString()
    }

    fun looksLikePayment(node: AccessibilityNodeInfo): Boolean = isPaymentText(texts(node))

    fun isSensitiveField(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val about = listOfNotNull(node.text, node.hintText, node.contentDescription, node.viewIdResourceName).joinToString(" ")
        return isSensitiveText(about)
    }

    /** El elemento más de encima en un punto, en las coordenadas de la descripción (las de la IA). */
    fun nodeAt(screen: ScreenState, x: Int, y: Int): AccessibilityNodeInfo? {
        val rx = (x / screen.scale).toInt()
        val ry = (y / screen.scale).toInt()
        val r = Rect()
        return screen.nodes.lastOrNull { node ->
            node.getBoundsInScreen(r)
            r.contains(rx, ry)
        }
    }
}
