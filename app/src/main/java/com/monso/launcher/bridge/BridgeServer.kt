package com.monso.launcher.bridge

import android.content.Context
import android.util.Log
import com.monso.launcher.data.AppGraph
import com.monso.launcher.data.config.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import java.io.BufferedInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * El servidor HTTP del puente: escucha en el puerto [BridgeControl.PORT] y atiende cada conexión en su propia
 * corrutina. Solo contesta a IPs de Tailscale o del propio móvil, y solo con la clave buena.
 */
class BridgeServer(context: Context, private val graph: AppGraph) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val slots = Semaphore(MAX_CONNECTIONS)
    private val executor = BridgeExecutor(context.applicationContext, graph)
    @Volatile private var socket: ServerSocket? = null

    private var tokenVersion = -1
    private var token: String? = null

    /** Abre el puerto (lanza IOException si está ocupado) y empieza a aceptar conexiones. */
    fun start() {
        val server = ServerSocket()
        server.reuseAddress = true
        // En todas las interfaces: la IP de Tailscale puede cambiar. Quién entra se decide al aceptar.
        server.bind(InetSocketAddress(BridgeControl.PORT), 16)
        socket = server
        scope.launch { acceptLoop(server) }
    }

    fun close() {
        runCatching { socket?.close() }
        socket = null
        scope.cancel()
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (e: IOException) {
                break
            }
            val address = client.inetAddress?.address
            if (address == null || !BridgeHttp.isAllowedAddress(address)) {
                // Fuera de Tailscale: se cierra sin decir nada.
                Log.w(TAG, "Conexión rechazada desde fuera de Tailscale")
                closeQuietly(client)
                continue
            }
            if (!slots.tryAcquire()) {
                closeQuietly(client)
                continue
            }
            scope.launch {
                try {
                    handle(client)
                } finally {
                    closeQuietly(client)
                    slots.release()
                }
            }
        }
    }

    private suspend fun handle(client: Socket) {
        try {
            client.soTimeout = READ_TIMEOUT_MS
            client.tcpNoDelay = true
            val input = BufferedInputStream(client.getInputStream())
            val reply = try {
                route(BridgeHttp.read(input))
            } catch (e: HttpProblem) {
                BridgeReply(e.status, BridgeExecutor.error("peticion", e.message ?: "Petición no válida."))
            }
            val out = client.getOutputStream()
            out.write(BridgeHttp.response(reply.status, reply.body.toString()))
            out.flush()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // Se ha cortado o ha tardado demasiado en mandar la petición: nada que contestar.
        }
    }

    private suspend fun route(req: HttpRequest): BridgeReply {
        if (!BridgeHttp.tokenMatches(BridgeHttp.bearer(req.header("authorization")), currentToken())) {
            return BridgeReply(401, BridgeExecutor.error("no_autorizado", "Falta la clave del puente o no es la buena (Authorization: Bearer <clave>)."))
        }
        val allowed = when (req.path) {
            "/estado", "/pantalla" -> "GET"
            "/accion", "/acciones" -> "POST"
            else -> return BridgeReply(404, BridgeExecutor.error("no_existe", "Rutas: GET /estado, GET /pantalla, POST /accion, POST /acciones."))
        }
        if (req.method != allowed) return BridgeReply(405, BridgeExecutor.error("metodo", "${req.path} va con $allowed."))
        return try {
            when (req.path) {
                "/estado" -> executor.status()
                "/pantalla" -> executor.screen(image = req.flag("imagen"), compact = req.flag("compacta"))
                "/accion" -> {
                    val body = BridgeActions.parseBody(req.bodyText)
                    val action = BridgeActions.parse(body)
                    executor.action(action, image = req.flag("imagen") || BridgeActions.wantsImage(body), compact = req.flag("compacta"))
                }
                else -> {
                    val macro = BridgeActions.parseMacro(BridgeActions.parseBody(req.bodyText))
                    executor.macro(macro.copy(imagen = macro.imagen || req.flag("imagen")), compact = req.flag("compacta"))
                }
            }
        } catch (e: ActionError) {
            BridgeReply(400, BridgeExecutor.error("accion", e.message ?: "Acción no válida."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Fallo atendiendo ${req.path}", e)
            BridgeReply(500, BridgeExecutor.error("interno", "Algo ha fallado en el móvil: ${e.javaClass.simpleName}."))
        }
    }

    /** La clave guardada, descifrada solo cuando cambia (no en cada petición). */
    @Synchronized
    private fun currentToken(): String? {
        val version = graph.secrets.changes.value
        if (version != tokenVersion) {
            token = graph.secrets.get(SecretStore.BRIDGE_TOKEN)
            tokenVersion = version
        }
        return token
    }

    private fun closeQuietly(socket: Socket) {
        runCatching { socket.close() }
    }

    private companion object {
        const val TAG = "MonsoPuente"
        const val MAX_CONNECTIONS = 8
        /** Para recibir la petición; lo que tarde la acción en hacerse no cuenta. */
        const val READ_TIMEOUT_MS = 15_000
    }
}
