package com.psjostrom.strimma.receiver

import android.app.ForegroundServiceStartNotAllowedException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.psjostrom.strimma.data.GlucoseReading

/**
 * Receives xDrip-compatible BG broadcasts from other CGM apps.
 *
 * Listens for `com.eveningoutpost.dexdrip.BgEstimate` intents sent by xDrip+,
 * Juggluco, AAPS, GlucoDataHandler, or any app using the xDrip broadcast format.
 * Extracts sgv (mg/dL) and forwards to StrimmaService.
 *
 * Ignores broadcasts from Strimma itself (SensorId = "Strimma") to prevent loops
 * when BG broadcast (send) is also enabled.
 *
 * Registered two ways while Data Source is xDrip Broadcast:
 * - At runtime, from StrimmaService with RECEIVER_EXPORTED. Since Android 8 this is the only
 *   way to receive broadcasts that don't name a package, such as xDrip+'s default.
 * - In the manifest, disabled by default and enabled by [setManifestReceiverEnabled]. Apps
 *   such as Juggluco list xDrip receivers with `PackageManager.queryBroadcastReceivers`,
 *   which only sees manifest receivers, and then send to each chosen package.
 *
 * A broadcast addressed to Strimma reaches both. [com.psjostrom.strimma.service.ReadingPipeline]
 * drops the second copy as a duplicate.
 */
class XdripBroadcastReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION = "com.eveningoutpost.dexdrip.BgEstimate"

        /**
         * Source tag stamped on the [GlucoseNotificationListener.EXTRA_SOURCE] extra so
         * downstream code (debug logs, [com.psjostrom.strimma.data.SensorIntervals] lookup)
         * can identify a reading as having arrived via the xDrip broadcast path. Falls
         * through to the 1-min default in [com.psjostrom.strimma.data.SensorIntervals]
         * because xDrip-style broadcasts originate from sensor-agnostic middleware.
         */
        const val SOURCE_TAG = "xdrip-broadcast"

        /**
         * Turns the manifest-declared receiver on or off, so Strimma only shows up in other
         * apps' xDrip receiver lists, and can only be woken by them, in xDrip Broadcast mode.
         */
        fun setManifestReceiverEnabled(context: Context, enabled: Boolean) {
            val state = if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context, XdripBroadcastReceiver::class.java),
                state,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return

        val sensorId = intent.getStringExtra("com.eveningoutpost.dexdrip.Extras.SensorId") ?: ""
        if (sensorId == "Strimma") return

        val sgv = intent.getDoubleExtra("com.eveningoutpost.dexdrip.Extras.BgEstimate", 0.0)
        val timestamp = intent.getLongExtra("com.eveningoutpost.dexdrip.Extras.Time", 0L)

        if (sgv <= 0.0 || timestamp <= 0L) {
            DebugLog.log(message = "xDrip broadcast: invalid data (sgv=$sgv, ts=$timestamp)")
            return
        }
        if (!GlucoseReading.isValidSgv(sgv)) {
            DebugLog.log(message = "xDrip broadcast: sgv ${sgv.toInt()} outside valid range")
            return
        }

        DebugLog.log(message = "xDrip broadcast: ${sgv.toInt()} mg/dL ts=$timestamp")

        val serviceIntent = Intent(context, com.psjostrom.strimma.service.StrimmaService::class.java).apply {
            action = GlucoseNotificationListener.ACTION_GLUCOSE_RECEIVED
            putExtra(GlucoseNotificationListener.EXTRA_MGDL, sgv)
            putExtra(GlucoseNotificationListener.EXTRA_TIMESTAMP, timestamp)
            putExtra(GlucoseNotificationListener.EXTRA_SOURCE, SOURCE_TAG)
        }
        // The manifest receiver can run while StrimmaService is stopped. Android 12+ refuses
        // to start a foreground service from the background unless the app is exempt (for
        // example, when battery optimisation is off for Strimma).
        try {
            context.startForegroundService(serviceIntent)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            DebugLog.log(message = "xDrip broadcast: service not running, reading dropped (${e.message})")
        }
    }
}
