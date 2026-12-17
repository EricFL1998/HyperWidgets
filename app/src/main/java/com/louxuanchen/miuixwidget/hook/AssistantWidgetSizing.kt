package com.louxuanchen.miuixwidget.hook

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import android.util.SizeF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.APP
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.ITEM
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.WIDGET_ITEM
import io.github.libxposed.api.XposedModule

internal object AssistantWidgetSizing {
    fun install(module: XposedModule, loader: ClassLoader, version: AssistantVersion, isStandardItem: (Any?) -> Boolean) {
        val host = loader.loadClass("$APP.core.view.WidgetHostView")
        val item = loader.loadClass(ITEM)
        val widgetItem = loader.loadClass(WIDGET_ITEM)
        val getItemInfo = host.getMethod("getItemInfo")
        val prepare = AppWidgetHostView::class.java.getDeclaredMethod("prepareView", View::class.java)
        module.hook(prepare).setId("assistant_widget_fill_content").intercept { chain ->
            val result = chain.proceed()
            val widgetHost = chain.thisObject
            if (host.isInstance(widgetHost) && isStandardItem(getItemInfo.invoke(widgetHost))) {
                val child = chain.args[0] as View
                val params = child.layoutParams as? FrameLayout.LayoutParams
                if (params != null) {
                    params.width = FrameLayout.LayoutParams.MATCH_PARENT
                    params.height = FrameLayout.LayoutParams.MATCH_PARENT
                    params.gravity = Gravity.FILL
                    params.setMargins(0, 0, 0, 0)
                    params.marginStart = 0
                    params.marginEnd = 0
                    child.layoutParams = params
                }
            }
            result
        }

        val compat = loader.loadClass("$APP.utils.${version.widgetCompat}")
        val initial = compat.getMethod("b", Context::class.java, widgetItem)
        module.hook(initial).setId("assistant_widget_initial_size").intercept { chain ->
            val options = chain.proceed() as? Bundle
            if (options != null && isStandardItem(chain.args[1])) addResponsiveSize(options)
            options
        }

        val intType = Int::class.javaPrimitiveType
        val resize = host.getDeclaredMethod("lambda\$onCardSizeChanged\$2", intType, item, intType, intType)
        val optionsForSize = compat.getMethod("h", Context::class.java, Bundle::class.java, intType, intType)
        val resizing = ThreadLocal<Boolean>()
        module.hook(optionsForSize).setId("assistant_widget_responsive_size").intercept { chain ->
            val result = chain.proceed()
            if (resizing.get() == true) addResponsiveSize(chain.args[1] as Bundle)
            result
        }
        module.hook(resize).setId("assistant_widget_resize_scope").intercept { chain ->
            val previous = resizing.get()
            resizing.set(isStandardItem(chain.args[1]))
            try {
                chain.proceed()
            } finally {
                if (previous == null) resizing.remove() else resizing.set(previous)
            }
        }
    }

    private fun addResponsiveSize(options: Bundle) {
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        if (width > 0 && height > 0) {
            options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,
                arrayListOf(SizeF(width.toFloat(), height.toFloat())))
        }
    }
}
