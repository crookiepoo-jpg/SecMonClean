package com.example.secmon.core

import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** FCM push pipe (v4.1.53): token stored private, alerts shown generic.
 *  Push alone never triggers actions — tap opens CORE, verify inside. */
class CoreFcmService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        getSharedPreferences("core_fcm", MODE_PRIVATE).edit().putString("token", token).apply()
    }
    override fun onMessageReceived(msg: RemoteMessage) {
        val title = msg.notification?.title ?: msg.data["title"] ?: "CORE alert"
        val body = msg.notification?.body ?: msg.data["body"] ?: "Open CORE to verify"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("core_alerts", "CORE alerts", NotificationManager.IMPORTANCE_HIGH))
        val n = NotificationCompat.Builder(this, "core_alerts")
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title).setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
        nm.notify((System.currentTimeMillis() % 100000).toInt(), n)
    }
}
