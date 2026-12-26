package com.example.secmon.core

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import java.util.UUID

/** v2.5.0 tag sniffing + own-beacon broadcast (pure logic + advertiser).
 *  Passive BLE advertisement classification only: no connecting, pairing,
 *  cloning, spoofing or tracking other people. Broadcast is CORE's own
 *  clearly-labelled beacon so Cody's other nodes (TV/verde/HUB) can see
 *  the Samsung. NFC: foreground tap read of UID + tech list only. */
data class TagVerdict(val kind: String, val isTag: Boolean,
                      val severity: String, val detail: String)

object TagLogic {
    const val BEACON_UUID = "c04e0001-5ec0-4d00-8000-000000000001"
    const val BEACON_LABEL = "CORE-SAMSUNG"

    fun classify(services: List<String>, manufacturer: String,
                 serviceData: String = "", name: String = ""): TagVerdict {
        val s = services.joinToString(" ").lowercase()
        val m = manufacturer.lowercase(); val d = serviceData.lowercase()
        val n = name.lowercase()
        return when {
            "1812" in s -> TagVerdict("HID keyboard/mouse", false, "CRITICAL",
                "HID service — reject pairing unless yours")
            "feaa" in s || "feaa:" in d -> TagVerdict("Eddystone beacon/tag", true, "WARNING",
                "Eddystone service feaa in advertisement")
            m.startsWith("004c:0215") || " 004c:0215" in m ->
                TagVerdict("iBeacon tag", true, "WARNING", "Apple iBeacon frame 0215")
            m.startsWith("004c:12") || " 004c:12" in m ->
                TagVerdict("FindMy/AirTag-like tag", true, "WARNING",
                    "Apple FindMy-type frame — identify/approve if yours")
            "fd5a" in s || "fd5a:" in d || "smarttag" in n -> TagVerdict("Samsung Find-network beacon", true,
                "WARNING", "fd5a SmartThings Find — Samsung device/tag broadcasting a rotating find-network ID")
            "fef3" in s || "fef3:" in d -> TagVerdict("Google Find-network beacon", true, "WARNING",
                "fef3 Google Find My Device network — a device or tag broadcasting a rotating find-network ID; if not yours and it stays close, treat as a tracker")
            "tile" in n || "airtag" in n -> TagVerdict("Tracker tag (named)", true,
                "WARNING", "tracker name in advertisement")
            "fe9f" in s || "fe9f:" in d -> TagVerdict("Tracker-like tag", true, "WARNING",
                "fe9f tracker-type service")
            "fe2c" in s -> TagVerdict("Fast Pair accessory", true, "OK",
                "Google Fast Pair fe2c — accessory, not a tracker by itself")
            "fd6f" in s -> TagVerdict("Exposure-notification beacon", false, "OK",
                "fd6f rotating exposure ID — not a tag")
            "tracker" in n || n.endsWith(" tag") -> TagVerdict("Tag (named)", true,
                "WARNING", "tag name in advertisement")
            else -> TagVerdict("", false, "OK", "")
        }
    }

    fun nfcKind(techs: List<String>): String {
        val t = techs.joinToString(" ")
        return when {
            "MifareClassic" in t -> "MIFARE Classic tag"
            "MifareUltralight" in t -> "MIFARE Ultralight/NTAG tag"
            "IsoDep" in t -> "ISO-DEP smartcard/tag"
            "Ndef" in t -> "NDEF tag"
            "NfcF" in t -> "FeliCa/NFC-F tag"
            "NfcV" in t -> "ISO15693/NFC-V tag"
            "NfcA" in t -> "NFC-A tag"
            "NfcB" in t -> "NFC-B tag"
            else -> "NFC tag"
        }
    }

    /** UID shown masked (first/last byte) — enough to recognise own tag. */
    fun maskUid(uidHex: String): String =
        if (uidHex.length <= 4) uidHex else uidHex.take(2) + "…" + uidHex.takeLast(2)

    fun beaconPayload(label: String = BEACON_LABEL): ByteArray =
        label.take(16).toByteArray(Charsets.US_ASCII)

    fun beaconJson(on: Boolean, status: String): String =
        "{\"on\":$on,\"uuid\":\"$BEACON_UUID\",\"label\":\"$BEACON_LABEL\"," +
        "\"status\":\"${BleExportLogic.esc(status)}\"}"

    /** One HUB fusion line per tag/beacon/NFC event (source=CORE sensor). */
    fun hubLines(tags: List<BleDevice>, beaconOn: Boolean, nfcTag: String): List<String> =
        tags.map { "CORE-TAG ${it.tagKind} ${it.address} rssi=${it.rssi ?: "?"} ${it.name}" } +
        listOf("CORE-BEACON ${if (beaconOn) "on" else "off"} $BEACON_LABEL") +
        (if (nfcTag.isBlank()) emptyList() else listOf("CORE-NFC $nfcTag"))
}

/** Own BLE beacon broadcast. Off by default; Cody toggles it. */
class OwnBeacon(private val ctx: Context) {
    @Volatile var on: Boolean = false; private set
    @Volatile var status: String = "off"; private set
    private var callback: AdvertiseCallback? = null

    private fun granted() = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_ADVERTISE) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(highPower: Boolean = false): String {
        if (on) return "beacon already ON ($status)"
        if (!granted()) { status = "PENDING Nearby-devices advertise permission needed"; return status }
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
            ?: run { status = "no Bluetooth"; return status }
        if (!adapter.isEnabled) { status = "PENDING turn Bluetooth ON"; return status }
        val advertiser = adapter.bluetoothLeAdvertiser
            ?: run { status = "PENDING BLE advertising unsupported on this phone"; return status }
        val uuid = ParcelUuid(UUID.fromString(TagLogic.BEACON_UUID))
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(if (highPower) AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY else AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(if (highPower) AdvertiseSettings.ADVERTISE_TX_POWER_HIGH else AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(false).setTimeout(0).build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false).setIncludeTxPowerLevel(true)
            .addServiceUuid(uuid)
            .addServiceData(uuid, TagLogic.beaconPayload()).build()
        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(s: AdvertiseSettings?) {
                on = true; status = "broadcasting ${TagLogic.BEACON_LABEL}" + if (highPower) " HIGH tx" else ""
            }
            override fun onStartFailure(errorCode: Int) {
                on = false; status = "PENDING advertise failed code=$errorCode"
            }
        }
        callback = cb
        return runCatching { advertiser.startAdvertising(settings, data, cb)
            on = true; status = "broadcasting ${TagLogic.BEACON_LABEL}"; "beacon ON: $status"
        }.getOrElse { on = false; status = "PENDING ${it.message ?: "advertise failed"}"; status }
    }

    /** v4.0.6 advert-builder broadcast: own CORE- label payload only,
     *  generic/own UUID or test manufacturer 0xFFFF. Never impersonates
     *  another device/maker. Caller enforces 30s auto-off. */
    @SuppressLint("MissingPermission")
    fun startCustom(presetId: String, rawLabel: String): String {
        if (on) stop()
        if (!granted()) { status = "PENDING Nearby-devices advertise permission needed"; return status }
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
            ?: run { status = "no Bluetooth"; return status }
        if (!adapter.isEnabled) { status = "PENDING turn Bluetooth ON"; return status }
        val advertiser = adapter.bluetoothLeAdvertiser
            ?: run { status = "PENDING BLE advertising unsupported on this phone"; return status }
        val label = AdvertBuilderLogic.cleanLabel(rawLabel)
        val payload = label.toByteArray(Charsets.US_ASCII)
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(false).setTimeout(0).build()
        val builder = AdvertiseData.Builder()
            .setIncludeDeviceName(false).setIncludeTxPowerLevel(true)
        when (presetId) {
            "battery", "devinfo" -> {
                val u = ParcelUuid(UUID.fromString(
                    if (presetId == "battery")
                        "0000180f-0000-1000-8000-00805f9b34fb"
                    else "0000180a-0000-1000-8000-00805f9b34fb"))
                builder.addServiceUuid(u); builder.addServiceData(u, payload)
            }
            "mfrtest" -> builder.addManufacturerData(0xFFFF, payload)
            else -> {
                val u = ParcelUuid(UUID.fromString(TagLogic.BEACON_UUID))
                builder.addServiceUuid(u); builder.addServiceData(u, payload)
            }
        }
        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(s: AdvertiseSettings?) {
                on = true; status = "broadcasting $label ($presetId) HIGH tx"
            }
            override fun onStartFailure(errorCode: Int) {
                on = false; status = "PENDING advertise failed code=$errorCode " +
                    "(payload too large for this radio? shorten label)"
            }
        }
        callback = cb
        return runCatching {
            advertiser.startAdvertising(settings, builder.build(), cb)
            on = true; status = "broadcasting $label ($presetId) HIGH tx"
            "advert ON: $status"
        }.getOrElse { on = false; status = "PENDING ${it.message ?: "advertise failed"}"; status }
    }

    @SuppressLint("MissingPermission")
    fun stop(): String {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        callback?.let { cb -> runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertising(cb) } }
        callback = null; on = false; status = "off"
        return "beacon OFF"
    }
}
