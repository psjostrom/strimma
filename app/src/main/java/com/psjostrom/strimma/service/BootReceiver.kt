package com.psjostrom.strimma.service

import android.app.ForegroundServiceStartNotAllowedException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.psjostrom.strimma.receiver.DebugLog

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = context.getSharedPreferences("strimma_sync", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("start_on_boot", true)) return

            val serviceIntent = Intent(context, StrimmaService::class.java)
            // Android 15+ also sends BOOT_COMPLETED when a force-stopped app is woken, for
            // example by an xDrip broadcast. Outside a real boot, Android 12+ refuses to start a
            // foreground service from the background unless the app is exempt.
            try {
                context.startForegroundService(serviceIntent)
            } catch (e: ForegroundServiceStartNotAllowedException) {
                DebugLog.log(message = "Boot: service not started (${e.message})")
            }
        }
    }
}
