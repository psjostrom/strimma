package com.psjostrom.strimma.receiver

import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.psjostrom.strimma.service.StrimmaService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class XdripBroadcastReceiverTest {

    private val now = System.currentTimeMillis()

    /** A context where Android refuses to start a foreground service from the background. */
    private class BackgroundStartRefused(base: Context) : ContextWrapper(base) {
        override fun startForegroundService(service: Intent): ComponentName? =
            throw ForegroundServiceStartNotAllowedException("not allowed in the background")
    }

    /** The receivers another app finds when it looks up xDrip receivers, as Juggluco does. */
    private fun strimmaReceiversFoundBy(context: Context): List<String> =
        context.packageManager
            .queryBroadcastReceivers(Intent(XdripBroadcastReceiver.ACTION), 0)
            .filter { it.activityInfo.packageName == context.packageName }
            .map { it.activityInfo.name }

    private fun bgEstimate(mgdl: Double, ts: Long, sensorId: String? = null) =
        Intent(XdripBroadcastReceiver.ACTION).apply {
            putExtra("com.eveningoutpost.dexdrip.Extras.BgEstimate", mgdl)
            putExtra("com.eveningoutpost.dexdrip.Extras.Time", ts)
            if (sensorId != null) putExtra("com.eveningoutpost.dexdrip.Extras.SensorId", sensorId)
        }

    // --- Discovery by other apps ---

    @Test
    fun `manifest receiver is hidden from xDrip receiver lookups by default`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertEquals(emptyList<String>(), strimmaReceiversFoundBy(context))
    }

    @Test
    fun `enabled manifest receiver shows up in xDrip receiver lookups`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        XdripBroadcastReceiver.setManifestReceiverEnabled(context, enabled = true)

        assertEquals(
            listOf(XdripBroadcastReceiver::class.java.name),
            strimmaReceiversFoundBy(context),
        )
    }

    @Test
    fun `disabling the manifest receiver hides it again`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        XdripBroadcastReceiver.setManifestReceiverEnabled(context, enabled = true)

        XdripBroadcastReceiver.setManifestReceiverEnabled(context, enabled = false)

        assertEquals(emptyList<String>(), strimmaReceiversFoundBy(context))
    }

    // --- Forwarding readings to StrimmaService ---

    @Test
    fun `valid reading is forwarded to StrimmaService`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        XdripBroadcastReceiver().onReceive(app, bgEstimate(mgdl = 123.0, ts = now))

        val started = shadowOf(app).nextStartedService
        assertNotNull(started)
        assertEquals(StrimmaService::class.java.name, started.component?.className)
        assertEquals(GlucoseNotificationListener.ACTION_GLUCOSE_RECEIVED, started.action)
        assertEquals(123.0, started.getDoubleExtra(GlucoseNotificationListener.EXTRA_MGDL, 0.0), 0.0)
        assertEquals(now, started.getLongExtra(GlucoseNotificationListener.EXTRA_TIMESTAMP, 0L))
        assertEquals(
            XdripBroadcastReceiver.SOURCE_TAG,
            started.getStringExtra(GlucoseNotificationListener.EXTRA_SOURCE),
        )
    }

    @Test
    fun `reading addressed to Strimma is forwarded too`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intent = bgEstimate(mgdl = 140.0, ts = now).setPackage(app.packageName)

        XdripBroadcastReceiver().onReceive(app, intent)

        assertNotNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `reading is dropped without a crash when Android refuses a background start`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // The manifest receiver can run while StrimmaService is stopped. Reaching the end of
        // the test is the assertion.
        XdripBroadcastReceiver().onReceive(BackgroundStartRefused(app), bgEstimate(mgdl = 123.0, ts = now))

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `Strimma's own broadcast is ignored`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        XdripBroadcastReceiver().onReceive(app, bgEstimate(mgdl = 123.0, ts = now, sensorId = "Strimma"))

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `reading without a value or timestamp is ignored`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        XdripBroadcastReceiver().onReceive(app, bgEstimate(mgdl = 0.0, ts = now))
        XdripBroadcastReceiver().onReceive(app, bgEstimate(mgdl = 123.0, ts = 0L))

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `reading outside the valid range is ignored`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        XdripBroadcastReceiver().onReceive(app, bgEstimate(mgdl = 1_000.0, ts = now))

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `other actions are ignored`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intent = bgEstimate(mgdl = 123.0, ts = now).setAction("com.example.OTHER")

        XdripBroadcastReceiver().onReceive(app, intent)

        assertNull(shadowOf(app).nextStartedService)
    }
}
