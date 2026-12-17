package com.louxuanchen.miuixwidget.hook

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View.MeasureSpec
import android.widget.RemoteViews

internal data class AssistantWidgetCandidate(
    val info: AppWidgetProviderInfo,
    val style: Int,
    val columns: Int,
    val rows: Int,
    val widthPx: Int,
    val heightPx: Int,
    val label: String,
    val appLabel: String,
)

internal object AssistantWidgetPreviews {
    fun load(context: Context, candidate: AssistantWidgetCandidate): Bitmap {
        val info = candidate.info
        val category = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
        val generated = runCatching {
            if (info.generatedPreviewCategories and category != 0) {
                AppWidgetManager.getInstance(context).getWidgetPreview(info.provider, info.profile, category)
            } else null
        }.getOrNull()
        generated?.let { snapshot(context, it, candidate) }?.let { return it }
        val preview = runCatching {
            info.loadPreviewImage(context, context.resources.displayMetrics.densityDpi)
        }.getOrNull()
        if (preview != null) return draw(preview)
        for (layout in listOf(info.previewLayout, info.initialLayout).filter { it != 0 }.distinct()) {
            snapshot(context, RemoteViews(info.provider.packageName, layout), candidate)?.let { return it }
        }
        val icon = runCatching { context.packageManager.getApplicationIcon(info.provider.packageName) }
            .getOrElse { context.packageManager.defaultActivityIcon }
        return draw(icon)
    }

    private fun draw(drawable: Drawable): Bitmap {
        val width = drawable.intrinsicWidth.coerceAtLeast(1)
        val height = drawable.intrinsicHeight.coerceAtLeast(1)
        val bitmap = createBitmap(width, height)
        val bounds = Rect(drawable.bounds)
        try {
            drawable.setBounds(0, 0, bitmap.width, bitmap.height)
            drawable.draw(Canvas(bitmap))
        } finally {
            drawable.bounds = bounds
        }
        return bitmap
    }

    private fun snapshot(context: Context, remote: RemoteViews, candidate: AssistantWidgetCandidate): Bitmap? = runCatching {
        val width = candidate.widthPx.coerceIn(1, 1600)
        val height = candidate.heightPx.coerceIn(1, 1600)
        val host = AppWidgetHostView(context)
        host.setAppWidget(AppWidgetManager.INVALID_APPWIDGET_ID, candidate.info)
        host.setPadding(0, 0, 0, 0)
        val widthSpec = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        host.measure(widthSpec, heightSpec)
        host.layout(0, 0, width, height)
        host.updateAppWidget(remote)
        if (host.childCount == 0) return null
        host.measure(widthSpec, heightSpec)
        host.layout(0, 0, width, height)
        createBitmap(width, height).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.scale(bitmap.width.toFloat() / width, bitmap.height.toFloat() / height)
            host.draw(canvas)
        }
    }.getOrNull()

    private fun createBitmap(width: Int, height: Int): Bitmap {
        val scale = minOf(1f, 600f / maxOf(width, height))
        return Bitmap.createBitmap((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888)
    }
}
