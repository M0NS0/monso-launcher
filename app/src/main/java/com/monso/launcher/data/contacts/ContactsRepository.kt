package com.monso.launcher.data.contacts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactHit(val id: Long, val lookupKey: String, val name: String)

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
