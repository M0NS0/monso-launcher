package com.monso.launcher.bridge

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.monso.launcher.MainActivity
import com.monso.launcher.MonsoApp
import com.monso.launcher.R
import com.monso.launcher.data.AppGraph
import com.monso.launcher.data.config.SecretStore
import com.monso.launcher.wellbeing.Notifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

/** Cómo está el puente, para verlo en Personalizar › Monso. */
sealed class BridgeStatus {
    data object Off : BridgeStatus()
    data object Active : BridgeStatus()
    /** Android no ha dejado arrancarlo ahora (en segundo plano): se arranca al volver al inicio. */
    data class Waiting(val reason: String) : BridgeStatus()
    data class Failed(val message: String) : BridgeStatus()
}

/**
 * El puente de Muse en un servicio en primer plano (tipo dataSync): mientras está encendido, Muse controla el
 * móvil desde otra máquina por Tailscale con [BridgeServer]. Notificación fija y discreta con «Apagar».
 */
class BridgeService : Service() {
    private val graph get() = (application as MonsoApp).graph
    private var server: BridgeServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            graph.config.update { it.copy(ai = it.ai.copy(bridgeEnabled = false)) }
            shutdown(BridgeStatus.Off)
            return START_NOT_STICKY
        }
        if (!graph.config.current.ai.bridgeEnabled) {
            shutdown(BridgeStatus.Off)
            return START_NOT_STICKY
        }
        // Android solo deja pasar a primer plano si se arranca con Monso a la vista (o justo tras encender el
        // móvil, según la versión). Si no se puede, se intenta otra vez al volver al inicio.
        val promoted = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        }.isSuccess
        if (!promoted) {
            shutdown(BridgeStatus.Waiting("Android no lo ha dejado arrancar en segundo plano; se enciende al volver al inicio"))
            return START_NOT_STICKY
        }
        if (server == null) {
            BridgeControl.token(graph)
            val s = BridgeServer(this, graph)
            val opened = runCatching { s.start() }
            if (opened.isFailure) {
                s.close()
                shutdown(BridgeStatus.Failed("No se ha podido abrir el puerto ${BridgeControl.PORT}: ${opened.exceptionOrNull()?.message ?: "ocupado"}"))
                return START_NOT_STICKY
            }
            server = s
        }
        running = true
        BridgeControl.statusState.value = BridgeStatus.Active
        return START_STICKY
    }

    /**
     * Desde Android 15, un servicio dataSync puede estar como mucho 6 horas al día en primer plano (el contador se
     * reinicia cada vez que se abre Monso). Al llegar al tope hay que pararlo; vuelve al ir al inicio.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        shutdown(BridgeStatus.Waiting("Android lo ha parado tras 6 horas seguidas; se vuelve a encender al ir al inicio"))
    }

    override fun onDestroy() {
        server?.close()
        server = null
        running = false
        if (BridgeControl.statusState.value == BridgeStatus.Active) BridgeControl.statusState.value = BridgeStatus.Off
        super.onDestroy()
    }

    private fun shutdown(status: BridgeStatus) {
        server?.close()
        server = null
        running = false
        BridgeControl.statusState.value = status
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun notification(): Notification {
        Notifier.ensureChannels(this)
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val off = PendingIntent.getService(
            this,
            1,
            Intent(this, BridgeService::class.java).setAction(ACTION_TURN_OFF),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, Notifier.BRIDGE)
            .setSmallIcon(R.drawable.ic_stat_monso)
            .setContentTitle("Puente de Muse activo")
            .setContentText("Muse puede usar el móvil por Tailscale, con su clave.")
            .setContentIntent(open)
            .addAction(0, "Apagar", off)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setColor(0xFFE9C857.toInt())
            .build()
    }

    companion object {
        const val ACTION_TURN_OFF = "com.monso.launcher.bridge.APAGAR"
        private const val NOTIFICATION_ID = 7500

        @Volatile
        var running = false
            private set
    }
}

/** Encender, apagar y la clave del puente. Todo lo llama la interfaz, el arranque de la app y el del móvil. */
object BridgeControl {
    const val PORT = 8765

    internal val statusState = MutableStateFlow<BridgeStatus>(BridgeStatus.Off)
    val status: StateFlow<BridgeStatus> = statusState.asStateFlow()

    /** Lo deja como dicen los ajustes: lo arranca si está encendido y no va, y lo para si está apagado. */
    fun ensure(context: Context) {
        val app = context.applicationContext as? MonsoApp ?: return
        if (app.graph.config.current.ai.bridgeEnabled) {
            if (!BridgeService.running) start(context)
        } else if (BridgeService.running) {
            stop(context)
        }
    }

    fun setEnabled(context: Context, on: Boolean) {
        val app = context.applicationContext as? MonsoApp ?: return
        app.graph.config.update { it.copy(ai = it.ai.copy(bridgeEnabled = on)) }
        if (on) start(context) else stop(context)
    }

    private fun start(context: Context) {
        // startService y no startForegroundService: si Android no deja pasar a primer plano, el servicio se para
        // solo sin el cierre forzoso de «no llamó a startForeground a tiempo».
        val started = runCatching { context.startService(Intent(context, BridgeService::class.java)) }.isSuccess
        if (!started && !BridgeService.running) {
            statusState.value = BridgeStatus.Waiting("Se encenderá al volver al inicio")
        }
    }

    private fun stop(context: Context) {
        runCatching { context.stopService(Intent(context, BridgeService::class.java)) }
        statusState.value = BridgeStatus.Off
    }

    /** La clave del puente; si no hay, se crea una (en el móvil, al azar) y se guarda cifrada. */
    @Synchronized
    fun token(graph: AppGraph): String =
        graph.secrets.get(SecretStore.BRIDGE_TOKEN)?.takeIf { it.isNotBlank() }
            ?: BridgeHttp.newToken().also { graph.secrets.set(SecretStore.BRIDGE_TOKEN, it) }

    /** Otra clave: la anterior deja de valer al momento. */
    @Synchronized
    fun regenerate(graph: AppGraph): String = BridgeHttp.newToken().also { graph.secrets.set(SecretStore.BRIDGE_TOKEN, it) }

    /** La IP de Tailscale del móvil (100.x.y.z), si la VPN está conectada. */
    fun tailscaleAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && BridgeHttp.isAllowedAddress(it.address) }
            ?.hostAddress
    }.getOrNull()
}
