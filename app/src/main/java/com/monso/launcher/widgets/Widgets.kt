package com.monso.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.util.SizeF
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs

/** Vista de widget que reconoce la pulsación larga (para quitarlo o cambiar su tamaño). */
class MonsoWidgetView(context: Context) : AppWidgetHostView(context) {
    var onLongPress: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var fired = false
    private val longPress = Runnable {
        fired = true
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        onLongPress?.invoke()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fired = false
                downX = ev.x
                downY = ev.y
                handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) handler.removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPress)
        }
        // Tras la pulsación larga, el widget no recibe el toque.
        return fired
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (fired) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) fired = false
            return true
        }
        return super.onTouchEvent(event)
    }
}

private class MonsoAppWidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        MonsoWidgetView(context)

    companion object {
        const val HOST_ID = 4711
    }
}

/** Los widgets de otras apps que se ponen en la pantalla de inicio. */
class WidgetRepository(private val context: Context) {
    private val host: AppWidgetHost = MonsoAppWidgetHost(context.applicationContext)
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context.applicationContext)
    private var listening = false

    fun startListening() {
        if (listening) return
        runCatching { host.startListening() }.onSuccess { listening = true }
    }

    fun stopListening() {
        if (!listening) return
        runCatching { host.stopListening() }
        listening = false
    }

    fun providersFor(packageName: String, user: UserHandle): List<AppWidgetProviderInfo> =
        runCatching { manager.getInstalledProvidersForPackage(packageName, user) }.getOrNull().orEmpty()

    fun allocate(): Int = host.allocateAppWidgetId()

    fun delete(id: Int) {
        runCatching { host.deleteAppWidgetId(id) }
    }

    fun bindIfAllowed(id: Int, info: AppWidgetProviderInfo): Boolean =
        runCatching { manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun needsConfiguration(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        val optional = (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        return !optional
    }

    /** Abre la pantalla de configuración del widget; el resultado llega a onActivityResult. */
    fun startConfiguration(activity: android.app.Activity, id: Int, requestCode: Int): Boolean =
        runCatching { host.startAppWidgetConfigureActivityForResult(activity, id, 0, requestCode, null) }.isSuccess

    fun createView(context: Context, id: Int, onLongPress: () -> Unit): MonsoWidgetView? {
        val info = info(id) ?: return null
        val view = host.createView(context, id, info) as? MonsoWidgetView ?: return null
        view.onLongPress = onLongPress
        return view
    }

    fun updateSize(view: AppWidgetHostView, widthDp: Float, heightDp: Float) {
        runCatching { view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp))) }
    }
}
