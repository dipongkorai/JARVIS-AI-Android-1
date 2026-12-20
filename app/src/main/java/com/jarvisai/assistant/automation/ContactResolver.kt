package com.jarvisai.assistant.automation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactMatch(val displayName: String, val number: String)

sealed interface ContactLookupResult {
    data class Exact(val match: ContactMatch) : ContactLookupResult
    data class Ambiguous(val matches: List<ContactMatch>) : ContactLookupResult
    data object PermissionMissing : ContactLookupResult
    data object NotFound : ContactLookupResult
    data class ProviderError(val reason: String) : ContactLookupResult
}

object ContactResolver {
    fun normalizeDigits(input: String): String = buildString(input.length) {
        input.forEach { c ->
            when (c) {
                in '০'..'৯' -> append('0' + (c - '০'))
                in '०'..'९' -> append('0' + (c - '०'))
                else -> append(c)
            }
        }
    }

    fun normalizeNumber(number: String): String {
        val normalized = normalizeDigits(number).trim()
        return buildString {
            normalized.forEachIndexed { index, c ->
                if (c.isDigit() || (c == '+' && index == 0 && isEmpty())) append(c)
            }
        }
    }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun lookupByName(context: Context, query: String): ContactLookupResult {
        if (!hasPermission(context)) return ContactLookupResult.PermissionMissing
        val q = normalizeDigits(query).trim()
        if (q.isBlank()) return ContactLookupResult.NotFound
        val matches = mutableListOf<ContactMatch>()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} LIKE ?"
        val args = arrayOf("%$q%")
        try {
            context.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && matches.size < 10) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                    val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else continue
                    if (name.isNotBlank() && number.isNotBlank()) {
                        matches += ContactMatch(name.trim(), number.trim())
                    }
                }
            }
        } catch (_: SecurityException) {
            return ContactLookupResult.PermissionMissing
        } catch (err: Exception) {
            return ContactLookupResult.ProviderError(err.message?.take(120) ?: "Contacts provider unavailable.")
        }
        val distinct = matches
            .map { it.copy(number = normalizeNumber(it.number).ifBlank { it.number.trim() }) }
            .filter { it.number.isNotBlank() }
            .distinctBy { normalizeNumber(it.number) }
        return when {
            distinct.isEmpty() -> ContactLookupResult.NotFound
            distinct.size == 1 -> ContactLookupResult.Exact(distinct.first())
            else -> ContactLookupResult.Ambiguous(distinct.take(5))
        }
    }

    fun lookupEmailByName(context: Context, query: String): ContactLookupResult {
        if (!hasPermission(context)) return ContactLookupResult.PermissionMissing
        val q = normalizeDigits(query).trim()
        if (q.isBlank()) return ContactLookupResult.NotFound
        val matches = mutableListOf<ContactMatch>()
        val uri = ContactsContract.CommonDataKinds.Email.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Email.ADDRESS
        )
        val selection = "${ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY} LIKE ?"
        val args = arrayOf("%$q%")
        try {
            context.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY)
                val addrIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
                while (cursor.moveToNext() && matches.size < 10) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                    val addr = if (addrIdx >= 0) cursor.getString(addrIdx).orEmpty() else continue
                    if (name.isNotBlank() && addr.contains("@")) {
                        matches += ContactMatch(name.trim(), addr.trim())
                    }
                }
            }
        } catch (_: SecurityException) {
            return ContactLookupResult.PermissionMissing
        } catch (err: Exception) {
            return ContactLookupResult.ProviderError(err.message?.take(120) ?: "Contacts email provider unavailable.")
        }
        val distinct = matches.distinctBy { it.number.lowercase() }
        return when {
            distinct.isEmpty() -> ContactLookupResult.NotFound
            distinct.size == 1 -> ContactLookupResult.Exact(distinct.first())
            else -> ContactLookupResult.Ambiguous(distinct.take(5))
        }
    }
}
