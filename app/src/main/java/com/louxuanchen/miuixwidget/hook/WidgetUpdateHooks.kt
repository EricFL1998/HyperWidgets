package com.louxuanchen.miuixwidget.hook

import android.widget.RemoteViews
import io.github.libxposed.api.XposedModule

internal object WidgetUpdateHooks {

    private const val APP_WIDGET_SERVICE = "com.android.server.appwidget.AppWidgetServiceImpl"

    private val publicUpdateNames = setOf(
        "updateAppWidget",
        "partiallyUpdateAppWidget",
        "updateAppWidgetProvider",
    )

    fun install(module: XposedModule, classLoader: ClassLoader, cfg: HookConfig) {
        val clazz = try {
            Class.forName(APP_WIDGET_SERVICE, false, classLoader)
        } catch (t: Throwable) {
            HookLog.w("AppWidgetServiceImpl not found", t)
            return
        }
        val all = clazz.declaredMethods.toList()
        val locked = all.filter { method ->
            method.name == "updateAppWidgetInstanceLocked" &&
                method.parameterTypes.any { it == RemoteViews::class.java }
        }
        val candidates = if (locked.isNotEmpty()) {
            locked
        } else {
            all.filter { method ->
                method.name in publicUpdateNames &&
                    method.parameterTypes.any { it == RemoteViews::class.java }
            }
        }
        if (candidates.isEmpty()) {
            HookLog.w("no AppWidgetServiceImpl update methods matched")
            return
        }
        for (method in candidates) {
            val viewsIndex = method.parameterTypes.indexOfFirst { it == RemoteViews::class.java }
            if (viewsIndex < 0) continue
            HookUtils.install(
                module,
                method,
                "aw_${method.name}_${method.parameterTypes.size}",
            ) { chain ->
                val args = ArrayList(chain.args)
                val views = args.getOrNull(viewsIndex) as? RemoteViews
                if (views == null) {
                    chain.proceed()
                } else {
                    val context = HookUtils.findContextField(chain.thisObject)
                        ?: HookUtils.systemContext(classLoader)
                    if (context == null) {
                        chain.proceed()
                    } else {
                        val transformed = RemoteViewsTransparency.transform(context, views, cfg)
                        if (transformed !== views) {
                            args[viewsIndex] = transformed
                            chain.proceed(args.toTypedArray())
                        } else {
                            chain.proceed()
                        }
                    }
                }
            }
        }
    }
}
