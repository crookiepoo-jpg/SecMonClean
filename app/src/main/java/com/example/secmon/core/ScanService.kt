package com.example.secmon.core

import android.app.*
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat

/** Foreground service so scanning survives screen-off. Honest, visible, stoppable. */
class ScanService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        CrashGuard.install(this)
        return CrashGuard.guard(this, "scan-service", START_NOT_STICKY) {
        val ch = NotificationChannel("scan", "SecMon scanning", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        val n = NotificationCompat.Builder(this, "scan")
            .setContentTitle("SecMon scanning")
            .setContentText("Wi-Fi / BLE / cell / LAN discovery active")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).build()
        startForeground(1, n)
        START_STICKY }
    }
}
