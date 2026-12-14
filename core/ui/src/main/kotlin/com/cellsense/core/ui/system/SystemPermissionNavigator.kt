package com.cellsense.core.ui.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Shared system permission and OEM power-settings navigation helpers.
 */
object SystemPermissionNavigator {

    fun openBatteryOptimizationSettings(
        context: Context,
        currentlyIgnoring: Boolean,
    ) {
        val pkgUri = Uri.fromParts("package", context.packageName, null)
        val requestIgnoreIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = pkgUri
        }
        val resolvedPkg = runCatching {
            requestIgnoreIntent.resolveActivity(context.packageManager)?.packageName
        }.getOrNull()
        val opensOemDetailsScreen = resolvedPkg == "com.miui.securitycenter" ||
            resolvedPkg == "com.miui.powerkeeper"

        val candidates = buildList {
            if (!currentlyIgnoring || opensOemDetailsScreen) {
                add(requestIgnoreIntent)
            }
            add(
                Intent().apply {
                    setClassName(
                        "com.miui.powerkeeper",
                        "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
                    )
                    putExtra("package_name", context.packageName)
                    putExtra("package_label", resolveAppLabel(context))
                },
            )
            add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            add(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = pkgUri
                },
            )
            add(Intent(Settings.ACTION_SETTINGS))
        }
        launchFirstResolvable(context, candidates)
    }

    fun openNotificationSettings(context: Context) {
        val pkgUri = Uri.fromParts("package", context.packageName, null)
        val candidates = listOf(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            },
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = pkgUri
            },
            Intent(Settings.ACTION_SETTINGS),
        )
        launchFirstResolvable(context, candidates)
    }

    fun openUsageAccessSettings(context: Context) {
        val pkgUri = Uri.fromParts("package", context.packageName, null)
        val candidates = listOf(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                data = pkgUri
            },
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        launchFirstResolvable(context, candidates)
    }

    private fun launchFirstResolvable(context: Context, intents: List<Intent>) {
        val pm = context.packageManager
        for (candidate in intents) {
            val intent = Intent(candidate).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = runCatching { intent.resolveActivity(pm) != null }.getOrDefault(false)
            if (!resolved) continue
            val started = runCatching { context.startActivity(intent) }.isSuccess
            if (started) return
        }
    }

    private fun resolveAppLabel(context: Context): String = runCatching {
        context.applicationInfo.loadLabel(context.packageManager).toString()
    }.getOrDefault("CellSense")
}
