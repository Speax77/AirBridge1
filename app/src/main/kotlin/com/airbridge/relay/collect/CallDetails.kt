package com.airbridge.relay.collect

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract.PhoneLookup
import androidx.core.content.ContextCompat
import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.RelayEvent
import com.airbridge.relay.util.PhoneArea
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object CallDetails {
    fun missedId(context: Context, call: IncomingCall, ended: Long): Long? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return null
        return runCatching {
            context.contentResolver.query(
                Calls.CONTENT_URI, arrayOf(Calls._ID, Calls.DATE, Calls.NUMBER, Calls.TYPE),
                "${Calls.DATE} BETWEEN ? AND ?", arrayOf((call.started - 2000).toString(), ended.toString()),
                "${Calls.DATE} DESC, ${Calls._ID} DESC"
            )?.use { rows ->
                while (rows.moveToNext()) {
                    if (call.matches(rows.getLong(1), ended, rows.getString(2))) {
                        return@use if (rows.getInt(3) == Calls.MISSED_TYPE) rows.getLong(0) else null
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun contact(context: Context, number: String): String? {
        if (number.isBlank() || ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        return runCatching {
            val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            context.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.trim()?.takeIf(String::isNotEmpty) else null
            }
        }.getOrNull()
    }

    fun event(context: Context, call: IncomingCall, missed: Boolean, label: String?, sim: Int): RelayEvent {
        val number = call.number.orEmpty()
        val name = contact(context, number) ?: label ?: if (number.isBlank()) "未知号码" else "陌生号码"
        val kind = if (missed) EventType.MISSED_CALL else EventType.CALL
        val title = if (missed) "未接来电 · $name" else "来电 · $name"
        val body = listOfNotNull(number.takeIf { it.isNotBlank() }, PhoneArea.lookup(context, number),
            SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(call.started))).joinToString("\n")
        return RelayEvent(kind, "call", title, body, simSlot = sim, timestamp = call.started)
    }
}
