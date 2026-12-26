package com.example.secmon.core

import android.content.Context
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.TelephonyManager

/** v4.1.46 Cellular scan + IMSI-catcher ("Stingray") heuristics. On an unrooted
 *  phone you can't actively scan the radio, but you CAN read the serving cell and
 *  its neighbours and flag the classic fake-cell tells: a 2G downgrade, a lone
 *  very-strong cell with no neighbours, or a serving tower whose MCC/MNC doesn't
 *  match your SIM. Read-only; needs Location + Phone permissions for cell lists. */
object CellGuard {

    private fun gen(c: CellInfo): String = when (c) {
        is CellInfoNr -> "5G"; is CellInfoLte -> "4G"
        is CellInfoWcdma -> "3G"; is CellInfoGsm -> "2G"
        is CellInfoCdma -> "2G/3G(CDMA)"; else -> "?"
    }

    private fun mccMnc(c: CellInfo): Pair<String, String> {
        val id = c.cellIdentity
        return when (id) {
            is CellIdentityLte -> (id.mccString ?: "") to (id.mncString ?: "")
            is CellIdentityNr -> (id.mccString ?: "") to (id.mncString ?: "")
            is CellIdentityGsm -> (id.mccString ?: "") to (id.mncString ?: "")
            is CellIdentityWcdma -> (id.mccString ?: "") to (id.mncString ?: "")
            else -> "" to ""
        }
    }

    private fun cellId(c: CellInfo): String {
        val id = c.cellIdentity
        return when (id) {
            is CellIdentityLte -> "CI ${id.ci} TAC ${id.tac} PCI ${id.pci} EARFCN ${id.earfcn}"
            is CellIdentityNr -> "NCI ${id.nci} TAC ${id.tac} PCI ${id.pci}"
            is CellIdentityGsm -> "CID ${id.cid} LAC ${id.lac} ARFCN ${id.arfcn}"
            is CellIdentityWcdma -> "CID ${id.cid} LAC ${id.lac} PSC ${id.psc}"
            else -> id.toString().take(40)
        }
    }

    private fun dbm(c: CellInfo): Int = runCatching { c.cellSignalStrength.dbm }.getOrDefault(0)

    fun analyze(ctx: Context): NetReport {
        val checks = mutableListOf<AppCheck>()
        val tm = ctx.getSystemService(TelephonyManager::class.java)
            ?: return NetReport(listOf(AppCheck("Cellular", CheckStatus.WARN,
                "no telephony service (tablet / no modem)")), "No cellular radio", CheckStatus.WARN)

        val simOp = runCatching { tm.simOperator ?: "" }.getOrDefault("")   // e.g. 310260
        val opName = runCatching { tm.networkOperatorName ?: "" }.getOrDefault("")
        val cells = runCatching { tm.allCellInfo.orEmpty() }.getOrElse {
            return NetReport(listOf(AppCheck("Cellular", CheckStatus.WARN,
                "can't read cells — grant Location + Phone permissions, and turn Wi-Fi-only off")),
                "Cellular unreadable (permissions)", CheckStatus.WARN)
        }
        if (cells.isEmpty())
            return NetReport(listOf(AppCheck("Cellular", CheckStatus.INFO,
                "no cells reported — airplane mode, Wi-Fi-only, or no signal")),
                "No cells in range", CheckStatus.INFO)

        var serving: CellInfo? = null; var neighbors = 0; var gsm = 0
        val rats = sortedSetOf<String>()
        for (c in cells) {
            val g = gen(c); rats += g
            val (mcc, mnc) = mccMnc(c)
            val reg = c.isRegistered
            if (reg) serving = c else neighbors++
            if (g == "2G") gsm++
            val st = if (reg) "SERVING" else "neighbour"
            checks += AppCheck("$g · $st${if (mcc.isNotBlank()) " · $mcc/$mnc" else ""}",
                if (reg) CheckStatus.INFO else CheckStatus.OK,
                "${cellId(c)} · ${dbm(c)} dBm" + if (reg && opName.isNotBlank()) " · $opName" else "")
        }

        // Heuristic 1: serving MCC/MNC vs your SIM
        serving?.let { s ->
            val (mcc, mnc) = mccMnc(s)
            val servOp = mcc + mnc
            if (servOp.isNotBlank() && simOp.isNotBlank() && servOp != simOp)
                checks += AppCheck("Operator match", CheckStatus.WARN,
                    "serving tower is $servOp but your SIM is $simOp — expected only when roaming; " +
                    "unexpected = possible fake cell")
            else checks += AppCheck("Operator match", CheckStatus.OK,
                "serving tower matches your SIM ($simOp)")
        }

        // Heuristic 2: 2G downgrade
        checks += AppCheck("2G / GSM downgrade",
            if (gsm > 0) CheckStatus.WARN else CheckStatus.OK,
            if (gsm > 0) "a 2G/GSM cell is present — 2G has weak/no encryption and is what IMSI " +
                "catchers force you onto. If you're normally on 4G/5G, treat it as suspicious; " +
                "consider disabling 2G in SIM settings"
            else "no 2G cells — not being downgraded")

        // Heuristic 3: lone serving cell, no neighbours
        checks += AppCheck("Neighbour cells",
            if (serving != null && neighbors == 0) CheckStatus.WARN else CheckStatus.OK,
            if (serving != null && neighbors == 0)
                "serving cell with NO neighbours — a real tower almost always has neighbours; a " +
                "lone, strong cell is the classic IMSI-catcher signature"
            else "$neighbors neighbour cell(s) visible — normal")

        checks.add(0, AppCheck("Radio", CheckStatus.INFO,
            "${cells.size} cell(s): ${rats.joinToString(", ")} · operator ${opName.ifBlank { "?" }}"))

        val worst = checks.maxByOrNull { it.status.ordinal }?.status ?: CheckStatus.OK
        val verdict = when (worst) {
            CheckStatus.BAD -> "Cellular: strong fake-cell indicators — move and re-scan"
            CheckStatus.WARN -> "Cellular: review the amber items (2G / lone cell / operator mismatch)"
            else -> "Cellular: normal — ${rats.joinToString("/")}, neighbours present"
        }
        return NetReport(checks, verdict, worst)
    }
}
