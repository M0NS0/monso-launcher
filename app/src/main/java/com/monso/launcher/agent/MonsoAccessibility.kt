package com.monso.launcher.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.Base64
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.monso.launcher.MonsoApp
import com.monso.launcher.R
import com.monso.launcher.data.AppGraph
import com.monso.launcher.ui.theme.colorsFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/** Lo que Monso ve de la pantalla: texto para la IA, los elementos numerados y una captura opcional. */
class ScreenState(
    val packageName: String,
    val description: String,
    val nodes: List<AccessibilityNodeInfo>,
    /** Escala de la pantalla real a las coordenadas que ve la IA. */
    val scale: Float,
    val imageBase64: String?,
)

/**
 * Servicio de accesibilidad de Monso. Sirve para tres cosas:
 * saber qué app está delante (límites y recordatorios), mostrar avisos encima de otras apps
 * y, cuando se lo pides, usar las apps por ti (leer la pantalla, tocar, escribir, deslizar).
 */
class MonsoAccessibility : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val imePackages = HashSet<String>()
    @Volatile private var lastContentChange = 0L
    private var nudgeView: View? = null
    private var agentView: View? = null
    private var agentLabel: TextView? = null

    private fun graph(): AppGraph? = (applicationContext as? MonsoApp)?.graph

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        runningState.value = true
        imePackages.clear()
        runCatching {
            getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { imePackages += it.packageName }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val pkg = e.packageName?.toString() ?: return
                if (pkg == packageName && (nudgeView != null || agentView != null)) return
                if (pkg in IGNORED || pkg in imePackages) return
                if (foregroundState.value != pkg) {
                    foregroundState.value = pkg
                    graph()?.wellbeing?.onForeground(pkg)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> lastContentChange = SystemClock.uptimeMillis()
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        hideNudge()
        hideAgent()
        hideTalk()
        if (instance === this) instance = null
        runningState.value = false
    }

    // ------------------------------------------------------------ acciones globales

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun openNotificationShade(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun openQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
    fun lockScreen(): Boolean = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    fun takeScreenshotNow(): Boolean = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun closeShade(): Boolean = performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)

    /** Resultado de tocar un interruptor de los ajustes rápidos. */
    enum class QuickToggle { Done, Already, NotFound }

    /**
     * Enciende o apaga una función desde los ajustes rápidos (wifi, bluetooth, datos…), lo que Android
     * no deja hacer directamente a las apps: los abre, busca el botón por su nombre y los cierra.
     */
    suspend fun toggleQuickSetting(labels: List<String>, on: Boolean): QuickToggle {
        if (!performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)) return QuickToggle.NotFound
        try {
            var tile: AccessibilityNodeInfo? = null
            for (attempt in 0 until 4) {
                delay(if (attempt == 0) 900L else 500L)
                tile = findTile(labels)
                if (tile != null) break
            }
            val found = tile ?: return QuickToggle.NotFound
            if (tileState(found) == on) return QuickToggle.Already
            val ok = click(found)
            delay(700)
            return if (ok) QuickToggle.Done else QuickToggle.NotFound
        } finally {
            closeShade()
        }
    }

    private fun norm(text: CharSequence?): String =
        java.text.Normalizer.normalize(text?.toString().orEmpty(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").lowercase().replace('-', ' ').trim()

    private fun findTile(labels: List<String>): AccessibilityNodeInfo? {
        val wanted = labels.map { norm(it) }
        fun matches(n: AccessibilityNodeInfo): Boolean {
            val label = norm(n.contentDescription ?: n.text)
            return label.isNotEmpty() && wanted.any { w -> label == w || label.startsWith("$w,") || label.startsWith("$w ") || label.startsWith("$w.") }
        }
        val roots = (windows ?: emptyList()).mapNotNull { it.root }.filter { it.packageName?.toString() == "com.android.systemui" || it.packageName?.toString()?.contains("systemui") == true }
        for (root in roots.ifEmpty { listOfNotNull(rootInActiveWindow) }) {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var seen = 0
            while (queue.isNotEmpty() && seen < 600) {
                val n = queue.removeFirst()
                seen++
                if (n.isVisibleToUser && matches(n)) return n
                for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    /** true encendido, false apagado, null si no se sabe. Mira el botón y los que lo contienen. */
    private fun tileState(node: AccessibilityNodeInfo): Boolean? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 3) {
            if (current.isCheckable) return current.isChecked
            val words = norm(listOfNotNull(current.stateDescription, current.contentDescription, current.text).joinToString(" "))
            when {
                Regex("\\b(desactivad[oa]|apagad[oa]|off|desconectad[oa])\\b").containsMatchIn(words) -> return false
                Regex("\\b(activad[oa]|encendid[oa]|on|conectad[oa])\\b").containsMatchIn(words) -> return true
            }
            current = current.parent
            depth++
        }
        return null
    }

    /** Lo que se lee ahora en la pantalla (para «¿qué pone aquí?»): la app y sus textos, en orden. */
    fun screenText(maxChars: Int = 1600): Pair<String, String>? {
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty()
        val texts = LinkedHashSet<String>()
        var total = 0
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (total > maxChars || depth > 40 || !n.isVisibleToUser) return
            if (n.isPassword) return
            val t = (n.text ?: n.contentDescription)?.toString()?.trim()?.replace('\n', ' ').orEmpty()
            if (t.length > 1 && texts.add(t.take(300))) total += t.length.coerceAtMost(300)
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        return pkg to texts.joinToString(" · ").take(maxChars)
    }

    // ------------------------------------------------------------ lectura de la pantalla

    /** Activa los avisos de cambios de contenido solo mientras Monso usa una app (ahorra batería). */
    fun watchContent(on: Boolean) {
        val info = serviceInfo ?: return
        info.eventTypes = if (on) BASE_EVENTS or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED else BASE_EVENTS
        serviceInfo = info
    }

    /** Espera a que la pantalla deje de cambiar (o a que pase el tiempo máximo). */
    suspend fun waitForIdle(maxMs: Long = 3_000L, quietMs: Long = 450L) {
        val start = SystemClock.uptimeMillis()
        delay(300)
        while (SystemClock.uptimeMillis() - start < maxMs) {
            if (SystemClock.uptimeMillis() - lastContentChange >= quietMs) return
            delay(100)
        }
    }

    fun screenSize(): Pair<Int, Int> {
        val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        return bounds.width() to bounds.height()
    }

    suspend fun readScreen(withImage: Boolean, maxSide: Int = 1024, compact: Boolean = false): ScreenState {
        val (w, h) = screenSize()
        val scale = (maxSide.toFloat() / max(w, h)).coerceAtMost(1f)
        val root = rootInActiveWindow ?: windows?.firstOrNull { it.isActive }?.root
        val nodes = ArrayList<AccessibilityNodeInfo>()
        val lines = ArrayList<String>()
        val pkg = root?.packageName?.toString().orEmpty()
        if (root != null) walk(root, nodes, lines, scale, if (compact) COMPACT_NODES else MAX_NODES, !compact)
        val label = graph()?.labelFor(pkg) ?: pkg
        val text = buildString {
            append("App delante: ").append(label.ifBlank { "desconocida" })
            if (compact) {
                append(".\n")
                if (lines.isEmpty()) append("No hay elementos legibles.") else lines.forEach { append(it).append('\n') }
                return@buildString
            }
            if (pkg.isNotBlank()) append(" (").append(pkg).append(")")
            append(". Pantalla de ").append((w * scale).roundToInt()).append("×").append((h * scale).roundToInt()).append(".\n")
            if (lines.isEmpty()) {
                append("No hay elementos legibles: usa la captura y tocar_en.")
            } else {
                append("Elementos ([id] tipo «texto» acciones @x,y):\n")
                lines.forEach { append(it).append('\n') }
            }
        }
        val image = if (withImage) screenshotJpeg(scale) else null
        return ScreenState(pkg, text.trimEnd(), nodes, scale, image)
    }

    private fun walk(
        node: AccessibilityNodeInfo,
        out: MutableList<AccessibilityNodeInfo>,
        lines: MutableList<String>,
        scale: Float,
        limit: Int,
        coords: Boolean,
    ) {
        if (out.size >= limit) return
        if (!node.isVisibleToUser) return
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val hint = node.hintText?.toString()?.trim().orEmpty()
        val clickable = node.isClickable || node.isLongClickable
        val labelled = text.isNotEmpty() || desc.isNotEmpty() || hint.isNotEmpty()
        val leafAction = clickable && node.childCount == 0
        if (labelled || node.isEditable || node.isScrollable || leafAction || node.isCheckable) {
            out += node
            val id = out.size
            val r = Rect()
            node.getBoundsInScreen(r)
            val kind = kindOf(node)
            val parts = ArrayList<String>()
            if (!coords && node.isEditable) {
                // Para el cerebro del móvil, claro y corto: si el campo está vacío o qué tiene escrito.
                val empty = text.isEmpty() || node.isShowingHintText
                val shownHint = hint.ifEmpty { if (node.isShowingHintText) text else "" }
                lines += when {
                    node.isPassword -> "[$id] campo de contraseña"
                    empty -> "[$id] campo vacío" + if (shownHint.isNotEmpty()) " {" + shownHint.take(50) + "}" else ""
                    else -> "[$id] campo con «" + text.take(90).replace('\n', ' ') + "»"
                }
            } else if (node.isPassword) {
                parts += "contraseña"
            } else {
                if (text.isNotEmpty()) parts += "«" + text.take(90).replace('\n', ' ') + "»"
                if (desc.isNotEmpty() && desc != text) parts += "(" + desc.take(70).replace('\n', ' ') + ")"
                if (hint.isNotEmpty() && text.isEmpty()) parts += "{" + hint.take(50) + "}"
            }
            if (!labelled && !node.isPassword) parts += "sin nombre"
            val actions = ArrayList<String>()
            if (clickable || hasClickableAncestor(node)) actions += "toca"
            if (node.isEditable) actions += "escribe"
            if (node.isScrollable) actions += "desliza"
            if (node.isCheckable) actions += if (node.isChecked) "activado" else "desactivado"
            if (node.isSelected) actions += "seleccionado"
            if (!node.isEnabled) actions += "desactivado"
            val x = (r.exactCenterX() * scale).roundToInt()
            val y = (r.exactCenterY() * scale).roundToInt()
            val where = if (coords) " @$x,$y" else ""
            if (coords || !node.isEditable) {
                lines += "[$id] $kind ${parts.joinToString(" ")} ${if (actions.isEmpty()) "" else actions.joinToString(",")}$where".replace("  ", " ").trimEnd()
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walk(child, out, lines, scale, limit, coords)
        }
    }

    private fun hasClickableAncestor(node: AccessibilityNodeInfo): Boolean {
        var p = node.parent
        var depth = 0
        while (p != null && depth < 4) {
            if (p.isClickable) return true
            p = p.parent
            depth++
        }
        return false
    }

    private fun kindOf(node: AccessibilityNodeInfo): String {
        val cls = node.className?.toString().orEmpty().substringAfterLast('.')
        return when {
            node.isEditable || cls.contains("EditText") -> "campo"
            cls.contains("Switch") -> "interruptor"
            cls.contains("CheckBox") -> "casilla"
            cls.contains("RadioButton") -> "opción"
            cls.contains("Button") -> "botón"
            cls.contains("Image") -> if (node.isClickable) "botón" else "imagen"
            node.isScrollable -> "lista"
            cls.contains("TextView") || cls == "Text" -> "texto"
            node.isClickable -> "elemento"
            else -> "texto"
        }
    }

    // ------------------------------------------------------------ acciones sobre la pantalla

    suspend fun click(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.isEnabled) {
                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                break
            }
            current = current.parent
            depth++
        }
        val r = Rect()
        node.getBoundsInScreen(r)
        return tap(r.exactCenterX(), r.exactCenterY())
    }

    /** Escribe en un campo (o en el que tenga el foco). Nunca en campos de contraseña. */
    fun type(node: AccessibilityNodeInfo?, text: String): Boolean {
        val target = node?.takeIf { it.isEditable } ?: findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (target.isPassword) return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun pressEnter(): Boolean {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    suspend fun scroll(direction: String): Boolean {
        val (w, h) = screenSize()
        val cx = w / 2f
        val cy = h / 2f
        return when (direction) {
            "arriba" -> swipe(cx, h * 0.30f, cx, h * 0.72f)
            "izquierda" -> swipe(w * 0.20f, cy, w * 0.82f, cy)
            "derecha" -> swipe(w * 0.82f, cy, w * 0.20f, cy)
            else -> swipe(cx, h * 0.72f, cx, h * 0.30f)
        }
    }

    suspend fun tap(x: Float, y: Float): Boolean = gesture(Path().apply { moveTo(x, y) }, 60L)

    suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 380L): Boolean =
        gesture(Path().apply { moveTo(x1, y1); lineTo(x2, y2) }, durationMs)

    private suspend fun gesture(path: Path, duration: Long): Boolean {
        // La píldora y la burbuja de Monso dejan pasar los toques mientras dura el gesto.
        withContext(Dispatchers.Main) { setOverlaysTouchable(false) }
        try {
            return dispatch(path, duration)
        } finally {
            withContext(Dispatchers.Main + NonCancellable) { setOverlaysTouchable(true) }
        }
    }

    private fun setOverlaysTouchable(touchable: Boolean) {
        val wm = getSystemService(WindowManager::class.java)
        for (view in listOfNotNull(agentView, talkView)) {
            val lp = view.layoutParams as? WindowManager.LayoutParams ?: continue
            lp.flags = if (touchable) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            runCatching { wm.updateViewLayout(view, lp) }
        }
    }

    private suspend fun dispatch(path: Path, duration: Long): Boolean = suspendCancellableCoroutine { cont ->
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        val description = GestureDescription.Builder().addStroke(stroke).build()
        val sent = dispatchGesture(
            description,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            },
            main,
        )
        if (!sent && cont.isActive) cont.resume(false)
    }

    /** Busca y pulsa el botón de enviar de un chat (WhatsApp, Mensajes…). */
    suspend fun clickSendButton(timeoutMs: Long = 7_000L): Boolean {
        val start = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - start < timeoutMs) {
            val root = rootInActiveWindow
            if (root != null) {
                val byId = listOf("com.whatsapp:id/send", "com.whatsapp.w4b:id/send")
                    .flatMap { id -> runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrDefault(emptyList()) }
                val byText = listOf("Enviar", "Send").flatMap { t ->
                    runCatching { root.findAccessibilityNodeInfosByText(t) }.getOrDefault(emptyList())
                }.filter { n ->
                    val d = n.contentDescription?.toString().orEmpty()
                    val t = n.text?.toString().orEmpty()
                    d.equals("Enviar", true) || d.equals("Send", true) || t.equals("Enviar", true) || t.equals("Send", true)
                }
                val button = (byId + byText).firstOrNull { it.isVisibleToUser && it.isEnabled }
                if (button != null) {
                    delay(250)
                    return click(button)
                }
            }
            delay(300)
        }
        return false
    }

    // ------------------------------------------------------------ captura

    private suspend fun screenshotJpeg(scale: Float): String? {
        val overlays = listOfNotNull(agentView, talkView)
        if (overlays.isNotEmpty()) {
            main.post { overlays.forEach { it.visibility = View.INVISIBLE } }
            delay(120)
        }
        val bitmap = try {
            capture()
        } finally {
            if (overlays.isNotEmpty()) main.post { overlays.forEach { it.visibility = View.VISIBLE } }
        } ?: return null
        return try {
            val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            val small = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
            val out = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 62, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun capture(): Bitmap? = suspendCancellableCoroutine { cont ->
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val buffer = screenshot.hardwareBuffer
                        val bitmap = runCatching {
                            Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                        }.getOrNull()
                        buffer.close()
                        if (cont.isActive) cont.resume(bitmap)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                },
            )
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    // ------------------------------------------------------------ capas encima de otras apps

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun font(bold: Boolean): Typeface? = runCatching {
        val base = ResourcesCompat.getFont(this, R.font.hanken_grotesk)
        if (bold) Typeface.create(base, 600, false) else base
    }.getOrNull()

    private data class Palette(val ink: Int, val ink2: Int, val line: Int, val paper: Int, val muted: Int, val accent: Int, val onAccent: Int)

    private fun palette(): Palette {
        val look = graph()?.config?.current?.look
        val c = if (look != null) colorsFor(look) else null
        // El fondo «mi fondo de pantalla» es translúcido: encima de otra app se usa el negro cálido.
        val dark = c == null || c.wallpaper
        return Palette(
            ink = if (dark) Color.parseColor("#0B0B0A") else c!!.ink.toArgb(),
            ink2 = if (dark) Color.parseColor("#141412") else c!!.ink2.toArgb(),
            line = if (dark) Color.parseColor("#3A3832") else c!!.line.toArgb(),
            paper = if (dark) Color.parseColor("#EFEBE1") else c!!.paper.toArgb(),
            muted = if (dark) Color.parseColor("#97928A") else c!!.muted.toArgb(),
            accent = c?.accent?.toArgb() ?: Color.parseColor("#E9C857"),
            onAccent = c?.onAccent?.toArgb() ?: Color.parseColor("#171300"),
        )
    }

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        typeface = font(bold)
        setLineSpacing(0f, 1.1f)
    }

    private fun button(text: String, primary: Boolean, p: Palette, onClick: () -> Unit): TextView =
        label(text, 15f, if (primary) p.onAccent else p.paper, bold = primary).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(13), dp(18), dp(13))
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                if (primary) setColor(p.accent) else setStroke(dp(1), p.line)
            }
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun overlayParams(fullScreen: Boolean): WindowManager.LayoutParams = WindowManager.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        if (fullScreen) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (fullScreen) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL),
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = if (fullScreen) Gravity.CENTER else Gravity.TOP }

    /** Tarjeta que tapa la app de delante hasta que eliges una opción. */
    fun showNudge(
        kicker: String,
        title: String,
        body: String,
        primary: String,
        secondary: String,
        onPrimary: () -> Unit,
        onSecondary: () -> Unit,
    ) = main.post {
        hideNudge()
        val p = palette()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(p.ink2)
                setStroke(dp(1), p.line)
            }
            addView(label(kicker.uppercase(), 11f, p.accent, bold = true).apply { letterSpacing = 0.1f })
            addView(
                label(title, 26f, p.paper, bold = true),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) },
            )
            addView(
                label(body, 15f, p.muted),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) },
            )
            val row = LinearLayout(this@MonsoAccessibility).apply { orientation = LinearLayout.VERTICAL }
            row.addView(
                button(primary, true, p) {
                    hideNudge()
                    onPrimary()
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            row.addView(
                button(secondary, false, p) {
                    hideNudge()
                    onSecondary()
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) },
            )
            addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(20) })
        }
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(222, 5, 5, 4))
            isClickable = true
            addView(
                card,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                    setMargins(dp(16), dp(16), dp(16), dp(40))
                },
            )
        }
        runCatching { getSystemService(WindowManager::class.java).addView(frame, overlayParams(fullScreen = true)) }
            .onSuccess { nudgeView = frame }
    }

    fun hideNudge() {
        val view = nudgeView ?: return
        nudgeView = null
        main.post { runCatching { getSystemService(WindowManager::class.java).removeView(view) } }
    }

    /** Píldora arriba mientras Monso usa una app: qué está haciendo y un botón para pararlo. */
    fun showAgent(text: String, onStop: () -> Unit) = main.post {
        val existing = agentLabel
        if (agentView != null && existing != null) {
            existing.text = text
            return@post
        }
        val p = palette()
        val status = label(text, 14f, p.paper).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val stop = label("Parar", 14f, p.accent, bold = true).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), p.accent)
            }
            setOnClickListener { onStop() }
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(p.accent)
            }
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(p.ink2)
                setStroke(dp(1), p.line)
            }
            addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(12) })
            addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(stop, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(10) })
        }
        val frame = FrameLayout(this).apply {
            setPadding(dp(12), dp(44), dp(12), 0)
            addView(pill)
        }
        runCatching { getSystemService(WindowManager::class.java).addView(frame, overlayParams(fullScreen = false)) }
            .onSuccess {
                agentView = frame
                agentLabel = status
            }
    }

    fun hideAgent() {
        val view = agentView ?: return
        agentView = null
        agentLabel = null
        main.post { runCatching { getSystemService(WindowManager::class.java).removeView(view) } }
    }

    private var talkView: View? = null
    private var talkLabel: TextView? = null
    private var talkDot: View? = null

    /** Burbuja abajo mientras hablas con Monso encima de otra app: qué oye o dice, y un botón para terminar. */
    fun showTalk(text: String, listening: Boolean, onOpen: () -> Unit, onStop: () -> Unit) = main.post {
        val existing = talkLabel
        if (talkView != null && existing != null) {
            existing.text = text
            talkDot?.alpha = if (listening) 1f else 0.45f
            return@post
        }
        val p = palette()
        val status = label(text, 15f, p.paper).apply {
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(p.accent)
            }
            alpha = if (listening) 1f else 0.45f
        }
        val close = label("×", 22f, p.muted).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(2), dp(12), dp(4))
            contentDescription = "Terminar la conversación"
            setOnClickListener { onStop() }
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(6), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(30).toFloat()
                setColor(p.ink2)
                setStroke(dp(1), p.line)
            }
            addView(dot, LinearLayout.LayoutParams(dp(12), dp(12)).apply { marginEnd = dp(14) })
            addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(close, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            isClickable = true
            setOnClickListener { onOpen() }
        }
        val frame = FrameLayout(this).apply {
            setPadding(dp(14), 0, dp(14), dp(28))
            addView(pill)
        }
        val params = overlayParams(fullScreen = false).apply { gravity = Gravity.BOTTOM }
        runCatching { getSystemService(WindowManager::class.java).addView(frame, params) }
            .onSuccess {
                talkView = frame
                talkLabel = status
                talkDot = dot
            }
    }

    fun hideTalk() {
        val view = talkView ?: return
        talkView = null
        talkLabel = null
        talkDot = null
        main.post { runCatching { getSystemService(WindowManager::class.java).removeView(view) } }
    }

    companion object {
        @Volatile
        var instance: MonsoAccessibility? = null
            private set

        private val runningState = MutableStateFlow(false)
        val running: StateFlow<Boolean> = runningState.asStateFlow()

        private val foregroundState = MutableStateFlow<String?>(null)
        val foreground: StateFlow<String?> = foregroundState.asStateFlow()

        private const val BASE_EVENTS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
        private const val MAX_NODES = 160
        /** El cerebro del móvil ve menos elementos: le cuesta más elegir entre muchos. */
        private const val COMPACT_NODES = 70
        private val IGNORED = setOf("com.android.systemui", "android")

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val component = ComponentName(context, MonsoAccessibility::class.java)
            return enabled.split(':').any {
                it.equals(component.flattenToString(), true) || it.equals(component.flattenToShortString(), true)
            }
        }

        fun openSettings(context: Context): Boolean = try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            false
        }
    }
}
