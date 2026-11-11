package com.monso.launcher.data.apps

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.concurrent.ConcurrentHashMap

data class IconPack(val packageName: String, val label: String)

/**
 * Packs de iconos de terceros (formato ADW/Nova: appfilter.xml).
 * Cada pack dice qué dibujo usar para cada actividad de cada app.
 */
class IconPacks(private val context: Context) {
    private val maps = ConcurrentHashMap<String, PackMap>()

    private class PackMap(val byComponent: Map<String, String>, val byPackage: Map<String, String>)

    fun installed(): List<IconPack> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, String>()
        for (action in ACTIONS) {
            val list = runCatching { pm.queryIntentActivities(Intent(action), PackageManager.GET_META_DATA) }.getOrDefault(emptyList())
            for (info in list) {
                val pkg = info.activityInfo.packageName
                if (pkg !in found) found[pkg] = info.loadLabel(pm).toString()
            }
        }
        return found.map { IconPack(it.key, it.value) }.sortedBy { it.label.lowercase() }
    }

    fun drawableFor(pack: String, component: ComponentName): Drawable? {
        if (pack.isBlank()) return null
        val map = mapFor(pack) ?: return null
        val name = map.byComponent["${component.packageName}/${component.className}"]
            ?: map.byPackage[component.packageName]
            ?: return null
        return drawable(pack, name)
    }

    fun clear() = maps.clear()

    /** Olvida lo leído de un pack (si se ha actualizado, para leer sus iconos nuevos). */
    fun forget(pack: String) {
        maps.remove(pack)
    }

    private fun mapFor(pack: String): PackMap? {
        maps[pack]?.let { return it }
        val parsed = runCatching { parse(pack) }.getOrNull() ?: return null
        maps[pack] = parsed
        return parsed
    }

    @SuppressLint("DiscouragedApi")
    private fun drawable(pack: String, name: String): Drawable? = runCatching {
        val res = context.packageManager.getResourcesForApplication(pack)
        val id = res.getIdentifier(name, "drawable", pack)
        if (id == 0) null else res.getDrawable(id, null)
    }.getOrNull()

    @SuppressLint("DiscouragedApi")
    private fun parse(pack: String): PackMap {
        val res: Resources = context.packageManager.getResourcesForApplication(pack)
        val byComponent = HashMap<String, String>()
        val byPackage = HashMap<String, String>()
        val xmlId = res.getIdentifier("appfilter", "xml", pack)
        val parser: XmlPullParser = if (xmlId != 0) {
            res.getXml(xmlId)
        } else {
            XmlPullParserFactory.newInstance().newPullParser().apply { setInput(res.assets.open("appfilter.xml"), "utf-8") }
        }
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "item") {
                val component = parser.getAttributeValue(null, "component")
                val drawable = parser.getAttributeValue(null, "drawable")
                if (component != null && !drawable.isNullOrBlank()) {
                    val inner = component.removePrefix("ComponentInfo{").removeSuffix("}")
                    val pkg = inner.substringBefore('/')
                    var cls = inner.substringAfter('/', "")
                    if (cls.startsWith(".")) cls = pkg + cls
                    if (pkg.isNotBlank()) {
                        if (cls.isNotBlank()) byComponent.putIfAbsent("$pkg/$cls", drawable)
                        byPackage.putIfAbsent(pkg, drawable)
                    }
                }
            }
            event = parser.next()
        }
        return PackMap(byComponent, byPackage)
    }

    private companion object {
        val ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.teslacoilsw.launcher.THEME",
            "com.anddoes.launcher.THEME",
            "com.gau.go.launcherex.theme",
            "app.lawnchair.icons.THEMED_ICON",
        )
    }
}
