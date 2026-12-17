package com.louxuanchen.miuixwidget.ui

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.louxuanchen.miuixwidget.ConfigKeys

data class WidgetApp(
    val packageName: String,
    val label: String,
    val providerCount: Int,
    val icon: ImageBitmap?,
)

fun loadWidgetApps(context: Context): List<WidgetApp> {
    val counts = LinkedHashMap<String, Int>()
    try {
        val manager = AppWidgetManager.getInstance(context)
        val providers = manager.installedProviders ?: emptyList()
        for (provider in providers) {
            val packageName = provider.provider?.packageName ?: continue
            if (packageName == ConfigKeys.MODULE_PACKAGE) continue
            counts[packageName] = (counts[packageName] ?: 0) + 1
        }
    } catch (_: Throwable) {
    }

    val pm = context.packageManager
    val result = ArrayList<WidgetApp>()
    for ((packageName, count) in counts) {
        var label = packageName
        var icon: ImageBitmap? = null
        try {
            val appInfo = pm.getApplicationInfo(packageName, 0)
            label = pm.getApplicationLabel(appInfo).toString()
            icon = drawableToImageBitmap(pm.getApplicationIcon(appInfo))
        } catch (_: Throwable) {
        }
        result.add(WidgetApp(packageName, label, count, icon))
    }
    return result.sortedWith(
        compareBy({ it.label.lowercase() }, { it.packageName }),
    )
}

private fun drawableToImageBitmap(drawable: Drawable?): ImageBitmap? {
    if (drawable == null) return null
    return try {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}
