package com.monso.launcher.data.contacts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactHit(val id: Long, val lookupKey: String, val name: String)

/** Un contacto con teléfono que podría ser al que se refiere el usuario. */
data class ContactCandidate(val id: Long, val name: String, val number: String, val starred: Boolean)

/** Búsqueda de contactos para el buscador (necesita permiso de contactos). */
class ContactsRepository(private val context: Context) {

    fun granted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun search(query: String, limit: Int = 4): List<ContactHit> {
        if (!granted() || query.isBlank()) return emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(query))
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
        )
        val out = ArrayList<ContactHit>()
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    out += ContactHit(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())
                }
            }
        }
        return out.filter { it.name.isNotBlank() }
    }

    /** Nombre y teléfono del contacto que mejor encaja con lo dicho («Laura», «mamá»…). */
    fun numberFor(name: String): Pair<String, String>? {
        val hit = search(name.trim(), limit = 1).firstOrNull() ?: return null
        val number = firstNumber(hit) ?: return null
        return hit.name to number
    }

    /**
     * Los contactos con teléfono que encajan con lo dicho (para elegir si hay varios), con su mejor número: el
     * predeterminado o, si no, el móvil.
     */
    fun candidates(name: String, limit: Int = 12): List<ContactCandidate> {
        if (!granted() || name.isBlank()) return emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(name.trim()))
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.STARRED,
            ContactsContract.Contacts.HAS_PHONE_NUMBER,
        )
        val found = ArrayList<Triple<Long, String, Boolean>>()
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                while (c.moveToNext() && found.size < limit) {
                    if (c.getInt(3) == 0) continue
                    val label = c.getString(1).orEmpty()
                    if (label.isNotBlank() && found.none { it.first == c.getLong(0) }) found += Triple(c.getLong(0), label, c.getInt(2) == 1)
                }
            }
        }
        // El mismo número dos veces (un contacto repetido en dos cuentas sin unir) es la misma persona: no se pregunta.
        return found.mapNotNull { (id, label, starred) -> bestNumber(id)?.let { ContactCandidate(id, label, it, starred) } }
            .sortedByDescending { it.starred }
            .distinctBy { it.number.filter(Char::isDigit).takeLast(9) }
    }

    /** El número predeterminado del contacto o, si no tiene, el móvil, o el primero. */
    private fun bestNumber(id: Long): String? = runCatching {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.TYPE,
            ),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(id.toString()),
            null,
        )?.use { c ->
            var best: String? = null
            var bestRank = -1
            while (c.moveToNext()) {
                val number = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                val rank = when {
                    c.getInt(1) != 0 -> 3
                    c.getInt(2) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> 2
                    else -> 1
                }
                if (rank > bestRank) {
                    best = number
                    bestRank = rank
                }
            }
            best
        }
    }.getOrNull()

    fun open(hit: ContactHit): Boolean = start(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.getLookupUri(hit.id, hit.lookupKey)))

    fun dial(hit: ContactHit): Boolean {
        val number = firstNumber(hit) ?: return open(hit)
        return start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
    }

    fun message(hit: ContactHit): Boolean {
        val number = firstNumber(hit) ?: return open(hit)
        return start(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))))
    }

    private fun firstNumber(hit: ContactHit): String? = runCatching {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(hit.id.toString()),
            null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }
}
