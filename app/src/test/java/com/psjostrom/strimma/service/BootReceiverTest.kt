package com.psjostrom.strimma.service

import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class BootReceiverTest {

    /** A context where Android refuses to start a foreground service from the background. */
    private class BackgroundStartRefused(base: Context) : ContextWrapper(base) {
        override fun startForegroundService(service: Intent): ComponentName? =
            throw ForegroundServiceStartNotAllowedException("not allowed in the background")
    }

    @Test
    fun `boot starts StrimmaService`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))

        val started = shadowOf(app).nextStartedService
        assertNotNull(started)
        assertEquals(StrimmaService::class.java.name, started.component?.className)
    }

    @Test
    fun `boot does not start StrimmaService when start on boot is off`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("strimma_sync", Context.MODE_PRIVATE)
            .edit().putBoolean("start_on_boot", false).commit()

        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `boot broadcast does not crash when Android refuses a background start`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // Android 15+ sends BOOT_COMPLETED when a force-stopped app is woken, where a
        // background start can be refused. Reaching the end of the test is the assertion.
        BootReceiver().onReceive(BackgroundStartRefused(app), Intent(Intent.ACTION_BOOT_COMPLETED))

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `other actions are ignored`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        BootReceiver().onReceive(app, Intent("com.example.OTHER"))

        assertNull(shadowOf(app).nextStartedService)
    }
}
