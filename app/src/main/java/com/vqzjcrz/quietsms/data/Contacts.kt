package com.vqzjcrz.quietsms.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import com.vqzjcrz.quietsms.core.Addresses
import java.util.concurrent.ConcurrentHashMap

data class Contact(val name: String, val photoUri: String?, val lookupKey: String?)

data class ContactPick(val name: String, val number: String, val label: String)

/** Contacts lookups with an in-memory cache. */
object Contacts {
    private val cache = ConcurrentHashMap<String, Contact>()
    private val misses = ConcurrentHashMap.newKeySet<String>()

    fun hasPermission(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun invalidate() {
        cache.clear()
        misses.clear()
    }

    fun lookup(context: Context, number: String): Contact? {
        if (number.isBlank() || !hasPermission(context)) return null
        if (!Addresses.isPhoneLike(number) && !Addresses.isEmail(number)) return null
        cache[number]?.let { return it }
        if (number in misses) return null
        val found = try {
            if (Addresses.isEmail(number)) lookupEmail(context, number) else lookupPhone(context, number)
        } catch (e: Exception) {
            null
        }
        if (found == null) misses += number else cache[number] = found
        return found
    }

    fun isContact(context: Context, number: String): Boolean = lookup(context, number) != null

    private fun lookupPhone(context: Context, number: String): Contact? {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val proj = arrayOf(
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI,
            ContactsContract.PhoneLookup.LOOKUP_KEY,
        )
        context.contentResolver.query(uri, proj, null, null, null)?.use { c ->
            if (c.moveToFirst()) return Contact(c.getString(0) ?: number, c.getString(1), c.getString(2))
        }
        return null
    }

    private fun lookupEmail(context: Context, email: String): Contact? {
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Email.CONTENT_LOOKUP_URI, Uri.encode(email))
        val proj = arrayOf(
            ContactsContract.Contacts.DISPLAY_NAME,
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
            ContactsContract.Contacts.LOOKUP_KEY,
        )
        context.contentResolver.query(uri, proj, null, null, null)?.use { c ->
            if (c.moveToFirst()) return Contact(c.getString(0) ?: email, c.getString(1), c.getString(2))
        }
        return null
    }

    /** Search contacts with phone numbers for the recipient picker. */
    fun search(context: Context, query: String, limit: Int = 30): List<ContactPick> {
        if (!hasPermission(context)) return emptyList()
        val uri = if (query.isBlank()) ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        else Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(query))
        val proj = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
        )
        val out = ArrayList<ContactPick>()
        try {
            context.contentResolver.query(uri, proj, null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")?.use { c ->
                val seen = HashSet<String>()
                while (c.moveToNext() && out.size < limit) {
                    val name = c.getString(0) ?: continue
                    val num = c.getString(1) ?: continue
                    if (!seen.add(name + Addresses.digitsOnly(num))) continue
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.resources, c.getInt(2), c.getString(3),
                    ).toString()
                    out += ContactPick(name, num, label)
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        return out
    }
}
