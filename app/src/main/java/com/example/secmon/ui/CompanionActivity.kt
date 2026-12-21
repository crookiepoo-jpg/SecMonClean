package com.example.secmon.ui

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.example.secmon.core.CompanionService
import com.example.secmon.core.CompanionStore

/** Transparent consent trampoline: Android shows MediaProjection dialog
 *  every session. On grant, starts CompanionService and finishes. */
class CompanionActivity : ComponentActivity() {
    private val launcher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK && r.data != null) {
            val svc = Intent(this, CompanionService::class.java)
                .putExtra("code", r.resultCode).putExtra("data", r.data)
            startForegroundService(svc)
        }
        finish()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!CompanionStore.paired(this)) { finish(); return }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        launcher.launch(mpm.createScreenCaptureIntent())
    }
}
