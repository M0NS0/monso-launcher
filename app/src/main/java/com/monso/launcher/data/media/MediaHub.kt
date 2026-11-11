package com.monso.launcher.data.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.monso.launcher.service.MonsoNotificationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NowPlaying(
    val packageName: String,
    val title: String,
    val artist: String,
    val playing: Boolean,
    val art: Bitmap?,
    val since: Long,
    /** Duración de la canción en ms (0 si la app no la dice). */
    val duration: Long = 0L,
    /** Por dónde iba (ms) en [positionAt] (reloj desde el arranque) y a qué velocidad avanza. */
    val position: Long = -1L,
    val positionAt: Long = 0L,
    val speed: Float = 1f,
) {
    /** Cuánto va de la canción (de 0 a 1) en este momento, o null si la app no lo dice. */
    fun progressAt(elapsedRealtime: Long): Float? {
        if (duration <= 0L || position < 0L) return null
        val now = if (playing) position + ((elapsedRealtime - positionAt) * speed).toLong() else position
        return (now.toFloat() / duration).coerceIn(0f, 1f)
    }
}

/**
 * Lo que suena ahora, a partir de las sesiones multimedia activas.
 * Necesita el acceso a notificaciones (Android lo exige para leer las sesiones de otras apps).
 */
object MediaHub {
    private val state = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private var manager: MediaSessionManager? = null
    private var controllers: List<MediaController> = emptyList()
    private var current: MediaController? = null
    private var lastPlaying = 0L

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        setControllers(list.orEmpty())
    }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
        override fun onSessionDestroyed() = refresh()
    }

    fun attach(context: Context) {
        val m = context.getSystemService(MediaSessionManager::class.java) ?: return
        val component = ComponentName(context, MonsoNotificationListener::class.java)
        try {
            m.removeOnActiveSessionsChangedListener(sessionsListener)
            m.addOnActiveSessionsChangedListener(sessionsListener, component, main)
            manager = m
            setControllers(m.getActiveSessions(component))
        } catch (e: SecurityException) {
            state.value = null
        }
    }

    fun detach() {
        runCatching { manager?.removeOnActiveSessionsChangedListener(sessionsListener) }
        setControllers(emptyList())
    }

    private fun setControllers(list: List<MediaController>) {
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers = list
        list.forEach { runCatching { it.registerCallback(callback, main) } }
        refresh()
    }

    private fun isPlaying(c: MediaController): Boolean = c.playbackState?.state in setOf(
        PlaybackState.STATE_PLAYING,
        PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_CONNECTING,
    )

    private fun refresh() {
        val playing = controllers.firstOrNull { isPlaying(it) }
        val chosen = playing ?: current?.takeIf { c -> controllers.any { it.sessionToken == c.sessionToken } } ?: controllers.firstOrNull()
        current = chosen
        val meta = chosen?.metadata
        if (chosen == null || meta == null) {
            state.value = null
            return
        }
        val now = System.currentTimeMillis()
        val isOn = isPlaying(chosen)
        if (isOn) lastPlaying = now
        // Una sesión en pausa solo se muestra un rato: luego desaparece para no distraer.
        main.removeCallbacks(expire)
        if (!isOn && now - lastPlaying > PAUSED_VISIBLE_MS) {
            state.value = null
            return
        }
        // Antes solo se miraba al cambiar algo en la sesión: una canción en pausa se quedaba en el inicio para siempre.
        if (!isOn) main.postDelayed(expire, PAUSED_VISIBLE_MS - (now - lastPlaying) + 1_000L)
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: return run { state.value = null }
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val art = runCatching {
            meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }.getOrNull()
        val previous = state.value
        val playback = chosen.playbackState
        state.value = NowPlaying(
            packageName = chosen.packageName,
            title = title,
            artist = artist,
            playing = isOn,
            art = art,
            since = if (previous?.title == title) previous.since else now,
            duration = runCatching { meta.getLong(MediaMetadata.METADATA_KEY_DURATION) }.getOrDefault(0L).coerceAtLeast(0L),
            position = playback?.position ?: -1L,
            positionAt = playback?.lastPositionUpdateTime ?: 0L,
            speed = playback?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
        )
    }

    private val expire = Runnable { refresh() }

    /** App de la última sesión, para pedirle que reproduzca algo. */
    fun lastPackage(): String? = current?.packageName

    fun playPause(): Boolean {
        val c = current ?: return false
        if (isPlaying(c)) c.transportControls.pause() else c.transportControls.play()
        return true
    }

    fun play(): Boolean = current?.transportControls?.play() != null
    fun pause(): Boolean = current?.transportControls?.pause() != null
    fun next(): Boolean = current?.transportControls?.skipToNext() != null
    fun previous(): Boolean = current?.transportControls?.skipToPrevious() != null

    fun open(context: Context): Boolean {
        val c = current ?: return false
        val activity = c.sessionActivity
        return try {
            if (activity != null) {
                activity.send()
            } else {
                val launch = context.packageManager.getLaunchIntentForPackage(c.packageName) ?: return false
                context.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    private const val PAUSED_VISIBLE_MS = 15 * 60_000L
}
