package com.example.secmon.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation

/** Read-only introspection of the device's NFC / contactless (HCE) stack:
 *  adapter state, registered Host-APDU services, their AIDs where visible,
 *  and which is the default payment handler. Uses QUERY_ALL_PACKAGES so it
 *  can see every service, but AIDs/secure data of OTHER apps may be empty —
 *  Android isolates that; CORE reports what the OS exposes, nothing more. */
object NfcDebug {
    data class Svc(
        val label: String, val pkg: String, val cls: String,
        val aids: List<String>, val defaultPayment: Boolean
    )

    fun adapterState(ctx: Context): String {
        val a = NfcAdapter.getDefaultAdapter(ctx) ?: return "no NFC adapter"
        val on = a.isEnabled
        val secure = runCatching { a.isSecureNfcEnabled }.getOrNull()
        return (if (on) "NFC ON" else "NFC OFF") +
            (if (secure == true) " · secure-NFC on" else "")
    }

    fun services(ctx: Context): List<Svc> {
        val pm = ctx.packageManager
        val adapter = NfcAdapter.getDefaultAdapter(ctx)
        val ce = adapter?.let { runCatching { CardEmulation.getInstance(it) }.getOrNull() }
        val intent = Intent("android.nfc.cardemulation.action.HOST_APDU_SERVICE")
        val resolved = runCatching {
            pm.queryIntentServices(intent, PackageManager.GET_META_DATA)
        }.getOrNull() ?: emptyList()
        val out = ArrayList<Svc>()
        for (ri in resolved) {
            val si = ri.serviceInfo ?: continue
            val comp = ComponentName(si.packageName, si.name)
            val label = runCatching { si.loadLabel(pm).toString() }
                .getOrNull()?.ifBlank { null } ?: si.name.substringAfterLast('.')
            val aids = LinkedHashSet<String>()
            if (ce != null) for (cat in listOf(CardEmulation.CATEGORY_PAYMENT, CardEmulation.CATEGORY_OTHER)) {
                runCatching { ce.getAidsForService(comp, cat) }.getOrNull()?.let { aids.addAll(it) }
            }
            val def = ce?.let {
                runCatching { it.isDefaultServiceForCategory(comp, CardEmulation.CATEGORY_PAYMENT) }.getOrNull()
            } ?: false
            out.add(Svc(label, si.packageName, si.name, aids.toList(), def))
        }
        return out.sortedWith(compareByDescending<Svc> { it.defaultPayment }.thenBy { it.label.lowercase() })
    }
}
