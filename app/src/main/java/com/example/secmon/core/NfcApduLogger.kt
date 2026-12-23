package com.example.secmon.core

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

/** Shared ring buffer of HCE (receiver-side) APDU traffic, newest first. */
object NfcHceLog {
    private const val MAX = 120
    val lines = java.util.concurrent.CopyOnWriteArrayList<String>()
    fun add(s: String) {
        lines.add(0, s)
        while (lines.size > MAX) lines.removeAt(lines.size - 1)
    }
    fun clear() { lines.clear() }
    private fun ts(): String =
        java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())
    fun rx(bytes: ByteArray?) =
        add("${ts()}  RX ${bytes?.size ?: 0}B  " + hex(bytes))
    fun tx(bytes: ByteArray?) = add("          TX " + hex(bytes))
    fun note(s: String) = add("${ts()}  -- $s --")
    fun hex(b: ByteArray?): String = b?.joinToString("") { "%02x".format(it) } ?: ""
}

/** CORE's own Host Card Emulation service. Registers a proprietary test
 *  AID (F0 range, no payment conflict) so a reader selecting it reaches
 *  CORE and every APDU is logged — receiver-side debugging. Does not and
 *  cannot see other apps' secure payment APDUs (per-AID OS/SE routing). */
class NfcApduLogger : HostApduService() {
    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        NfcHceLog.rx(commandApdu)
        val hex = NfcHceLog.hex(commandApdu).lowercase()
        // SELECT (00 A4 ...) -> 9000 OK; anything else -> 6F00 (no precise diag)
        val resp = if (hex.startsWith("00a4"))
            byteArrayOf(0x90.toByte(), 0x00) else byteArrayOf(0x6F.toByte(), 0x00)
        NfcHceLog.tx(resp)
        return resp
    }
    override fun onDeactivated(reason: Int) {
        NfcHceLog.note("deactivated reason=$reason")
    }
}
