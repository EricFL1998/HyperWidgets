package com.louxuanchen.miuixwidget.hook

import android.app.Activity
import android.graphics.drawable.Drawable
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.APP
import java.text.Collator

internal class WidgetAppRows(loader: ClassLoader) {
    val type: Class<*> = loader.loadClass("$APP.picker.business.list.bean.PickerListAppData")
    private val constructor = type.getConstructor(String::class.java, String::class.java, String::class.java,
        Int::class.javaPrimitiveType, String::class.java, String::class.java, Int::class.javaPrimitiveType,
        String::class.java, Drawable::class.java, Int::class.javaPrimitiveType)
    private val getPackage = type.getMethod("getAppPackage")

    fun packageName(row: Any): String = getPackage.invoke(row) as String

    fun create(activity: Activity, variants: Map<String, List<AssistantWidgetCandidate>>): List<Any> {
        val collator = Collator.getInstance(activity.resources.configuration.locales[0])
        return variants.entries.sortedWith { a, b ->
            collator.compare(a.value.first().appLabel, b.value.first().appLabel).takeIf { it != 0 }
                ?: a.key.compareTo(b.key)
        }.map { (pkg, widgets) ->
            val name = widgets.first().appLabel
            val icon = runCatching { activity.packageManager.getApplicationIcon(pkg) }
                .getOrElse { activity.packageManager.defaultActivityIcon }
            constructor.newInstance("1", pkg, name, 0, null, "", widgets.size, name, icon, 0)
        }
    }
}
