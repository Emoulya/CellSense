package com.cellsense.core.telemetry.service

import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidTelemetryMonitorControllerTest {

    @Test
    fun `isIgnoringBatteryOptimizations and hasNotificationPermission reflect system services`() {
        var ignoringBattery = false
        var notificationsEnabled = false
        val powerManager = mockk<PowerManager> {
            every { isInteractive } returns true
            every { isIgnoringBatteryOptimizations("com.cellsense.app") } answers { ignoringBattery }
        }
        val notificationManager = mockk<NotificationManager> {
            every { areNotificationsEnabled() } answers { notificationsEnabled }
        }
        val context = mockk<Context>(relaxed = true) {
            every { packageName } returns "com.cellsense.app"
            every { getSystemService(Context.POWER_SERVICE) } returns powerManager
            every { getSystemService(Context.NOTIFICATION_SERVICE) } returns notificationManager
        }
        val tracker = UiActivityTracker(context)
        val controller = AndroidTelemetryMonitorController(context, tracker)

        assertFalse(controller.isIgnoringBatteryOptimizations())
        assertFalse(controller.hasNotificationPermission())

        ignoringBattery = true
        notificationsEnabled = true
        assertTrue(controller.isIgnoringBatteryOptimizations())
        assertTrue(controller.hasNotificationPermission())
    }
}
