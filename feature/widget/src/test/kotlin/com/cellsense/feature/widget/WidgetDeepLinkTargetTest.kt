package com.cellsense.feature.widget

import com.cellsense.core.common.navigation.WidgetDeepLinkTarget
import com.cellsense.feature.widget.model.WidgetDashboardFooterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetDeepLinkTargetTest {

    @Test
    fun `fromWireKey allows only declared targets`() {
        WidgetDeepLinkTarget.entries.forEach { target ->
            assertEquals(target, WidgetDeepLinkTarget.fromWireKey(target.wireKey))
        }
        assertNull(WidgetDeepLinkTarget.fromWireKey(null))
        assertNull(WidgetDeepLinkTarget.fromWireKey(""))
        assertNull(WidgetDeepLinkTarget.fromWireKey("unknown_route"))
        assertNull(WidgetDeepLinkTarget.fromWireKey("HOME"))
    }

    @Test
    fun `receiverDefaultFooterMode distinguishes health and usage 4x4 receivers`() {
        assertEquals(
            WidgetDashboardFooterMode.APP_DRAIN,
            receiverDefaultFooterMode(CellSenseWidget4x4UsageReceiver::class.java.name),
        )
        assertEquals(
            WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
            receiverDefaultFooterMode(CellSenseWidget4x4HealthReceiver::class.java.name),
        )
        assertEquals(
            WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
            receiverDefaultFooterMode(CellSenseWidget4x2Receiver::class.java.name),
        )
    }

    @Test
    fun `all 6 widget receivers expose distinct GlanceAppWidget subclasses`() {
        val receivers = listOf(
            CellSenseWidget4x1Receiver(),
            CellSenseWidget2x2Receiver(),
            CellSenseWidget4x2Receiver(),
            CellSenseWidget2x3Receiver(),
            CellSenseWidget4x4HealthReceiver(),
            CellSenseWidget4x4UsageReceiver(),
        )
        val distinctClasses = receivers.map { it.glanceAppWidget::class.java }.toSet()
        assertEquals(receivers.size, distinctClasses.size)
    }
}
