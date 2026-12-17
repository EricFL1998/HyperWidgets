package com.louxuanchen.miuixwidget.hook

import android.appwidget.AppWidgetHostView
import android.content.ComponentName
import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.provider.Settings
import android.view.View
import android.view.ViewOutlineProvider
import java.util.WeakHashMap
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.APP
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.ITEM
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.WIDGET_ITEM
import io.github.libxposed.api.XposedModule

internal object AssistantWidgetAppearance {
    private val roundedOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val radius = 26f * view.resources.displayMetrics.density
            outline.setRoundRect(0, 0, view.width, view.height, radius.coerceAtMost(minOf(view.width, view.height) / 2f))
        }
    }

    fun install(module: XposedModule, loader: ClassLoader, config: HookConfig, version: AssistantVersion) {
        val widgetItem = loader.loadClass(WIDGET_ITEM)
        val item = loader.loadClass(ITEM)
        val host = loader.loadClass("$APP.core.view.WidgetHostView")
        val provider = widgetItem.getField("provider")
        val miuiWidget = item.getField("isMIUIWidget")
        val supportsBlur = item.getField("supportBackgroundBlur")
        val hostItem = host.getMethod("getItemInfo")
        val parse = widgetItem.getDeclaredMethod("parseWidgetMetaData")
        val clip = loader.loadClass("$APP.core.view.BaseWidgetCardView").getDeclaredMethod("clipChildCorner", View::class.java)
        fun eligible(widget: Any?): Boolean {
            if (!widgetItem.isInstance(widget) || miuiWidget.getBoolean(widget)) return false
            val component = provider.get(widget) as? ComponentName ?: return false
            return config.isPackageEnabled(component.packageName, assistant = true)
        }

        runCatching { AssistantWidgetSizing.install(module, loader, version, ::eligible) }
            .onFailure { HookLog.w("Assistant widget sizing hook unavailable", it) }

        module.hook(parse).setId("assistant_widget_material").intercept { chain ->
            val result = chain.proceed()
            try {
                val widget = chain.thisObject
                if (config.assistantBlur && eligible(widget)) supportsBlur.setBoolean(widget, true)
            } catch (e: Exception) {
                HookLog.w("Assistant widget blur capability unavailable", e)
            }
            result
        }

        module.hook(clip).setId("assistant_widget_radius").intercept { chain ->
            val result = chain.proceed()
            try {
                val view = chain.args[0] as? AppWidgetHostView
                if (config.assistantRadius && view != null && host.isInstance(view)) {
                    if (eligible(hostItem.invoke(view))) {
                        view.outlineProvider = roundedOutline
                        view.clipToOutline = true
                    }
                }
            } catch (e: Exception) {
                HookLog.w("Assistant widget outline unavailable", e)
            }
            result
        }

        runCatching {
            installBackgroundFallback(module, loader, host) { view ->
                config.assistantBlur && eligible(hostItem.invoke(view))
            }
        }.onFailure { HookLog.w("Assistant standard widget background hook unavailable", it) }
    }

    private fun installBackgroundFallback(
        module: XposedModule,
        loader: ClassLoader,
        host: Class<*>,
        enabledFor: (View) -> Boolean,
    ) {
        val material = "$APP.core.blur"
        val active = loader.loadClass("$material.b").getMethod("e")
        val scene = loader.loadClass("$material.MaterialScene")
        val widgetScene = scene.getField("WIDGET").get(null)
        val tier = loader.loadClass("$material.MaterialTierProvider").getMethod("a")
        val materialPolicy = loader.loadClass("$material.a").getMethod("a", scene, tier.returnType,
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
        val blurBlend = materialPolicy.returnType.getDeclaredField("b").apply { isAccessible = true }
        val hasMaterial = loader.loadClass("$APP.utils.s").getMethod("p", Context::class.java)
        val setBlur = host.getDeclaredMethod("setBlurIfNeed", View::class.java)
        val originalBackgrounds = WeakHashMap<View, ColorDrawable>()

        module.hook(setBlur).setId("assistant_widget_standard_background").intercept { chain ->
            val result = chain.proceed()
            try {
                val view = chain.thisObject as View
                val root = chain.args[0] as View
                if (root.id == android.R.id.background) {
                    val context = view.context
                    val enabled = enabledFor(view) && active.invoke(null) == true && blurBlend.getBoolean(
                        materialPolicy.invoke(null, widgetScene, tier.invoke(null),
                            Settings.Secure.getInt(context.contentResolver, "material_style", -1) == 1,
                            hasMaterial.invoke(null, context)),
                    )
                    if (enabled) {
                        (root.background as? ColorDrawable)?.let { background ->
                            originalBackgrounds[root] = background
                            root.background = null
                        }
                    } else {
                        val original = originalBackgrounds.remove(root)
                        if (root.background == null && original != null) root.background = original
                    }
                }
            } catch (e: Exception) {
                HookLog.w("Could not apply background material to the standard widget", e)
            }
            result
        }
    }
}
