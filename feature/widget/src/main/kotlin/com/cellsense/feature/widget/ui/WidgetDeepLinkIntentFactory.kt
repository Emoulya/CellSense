package com.cellsense.feature.widget.ui

import android.content.Context
import android.content.Intent
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionStartActivity
import com.cellsense.core.common.navigation.WidgetDeepLinkTarget

object WidgetDeepLinkIntentFactory {

    fun openRouteAction(
        context: Context,
        target: WidgetDeepLinkTarget,
    ): Action {
        val intent = buildIntent(context, target)
        return actionStartActivity(intent)
    }

    fun buildIntent(
        context: Context,
        target: WidgetDeepLinkTarget,
    ): Intent {
        val baseIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent().setPackage(context.packageName)
        return baseIntent.apply {
            action = WidgetDeepLinkTarget.ACTION_OPEN_WIDGET_ROUTE
            putExtra(WidgetDeepLinkTarget.EXTRA_WIDGET_ROUTE, target.wireKey)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }
}
