package com.monso.launcher.data.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.monso.launcher.data.config.WeatherConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class WeatherNow(
    val temp: Int,
    val max: Int,
    val min: Int,
    val code: Int,
    val isDay: Boolean,
    val place: String?,
    val fetchedAt: Long,
)

data class Place(val lat: Double, val lon: Double, val name: String)

/** El tiempo de Open-Meteo: sin cuenta ni clave, con ubicación aproximada o una ciudad. */
class WeatherRepository(private val context: Context) {
    private val state = MutableStateFlow<WeatherNow?>(null)
    val weather: StateFlow<WeatherNow?> = state.asStateFlow()
    private val executor = Executors.newSingleThreadExecutor()

    fun locationGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    suspend fun refresh(config: WeatherConfig, force: Boolean = false) = withContext(Dispatchers.IO) {
        if (config.mode == "off") {
            state.value = null
            return@withContext
        }
        val current = state.value
        if (!force && current != null && System.currentTimeMillis() - current.fetchedAt < 30 * 60_000L) return@withContext
        val place = when (config.mode) {
            "city" -> if (config.lat != null && config.lon != null) Place(config.lat, config.lon, config.city) else null
            else -> location()?.let { Place(it.latitude, it.longitude, "") }
        } ?: return@withContext
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
                "&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=1"
            val root = JSONObject(get(url))
            val now = root.getJSONObject("current")
            val daily = root.getJSONObject("daily")
            state.value = WeatherNow(
                temp = now.getDouble("temperature_2m").roundToInt(),
                max = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
                min = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
                code = now.optInt("weather_code", 3),
                isDay = now.optInt("is_day", 1) == 1,
                place = place.name.ifBlank { null },
                fetchedAt = System.currentTimeMillis(),
            )
        }
    }

    suspend fun geocode(name: String): Place? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(name, "UTF-8")}&count=1&language=es&format=json"
            val first = JSONObject(get(url)).optJSONArray("results")?.optJSONObject(0)
            if (first == null) null else Place(first.getDouble("latitude"), first.getDouble("longitude"), first.optString("name", name))
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private suspend fun location(): Location? {
        if (!locationGranted()) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
        val last = providers
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null) return last
        val provider = providers.firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
        return withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                try {
                    manager.getCurrentLocation(provider, null, executor) { loc -> if (cont.isActive) cont.resume(loc) }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

fun weatherLabel(code: Int): String = when (code) {
    0 -> "Despejado"
    1, 2 -> "Nubes y claros"
    3 -> "Nublado"
    45, 48 -> "Niebla"
    in 51..57 -> "Llovizna"
    in 61..67 -> "Lluvia"
    in 71..77, 85, 86 -> "Nieve"
    in 80..82 -> "Chubascos"
    in 95..99 -> "Tormenta"
    else -> ""
}

fun weatherGlyph(code: Int, isDay: Boolean): String = when (code) {
    0 -> if (isDay) "sun" else "moon"
    1, 2 -> "cloudsun"
    3, 45, 48 -> "cloud"
    in 51..67, in 80..82 -> "rain"
    in 71..77, 85, 86 -> "snow"
    in 95..99 -> "bolt"
    else -> "cloud"
}
