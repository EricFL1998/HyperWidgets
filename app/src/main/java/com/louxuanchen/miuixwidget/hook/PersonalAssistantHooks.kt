package com.louxuanchen.miuixwidget.hook

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.louxuanchen.miuixwidget.ConfigKeys
import io.github.libxposed.api.XposedModule

internal object PersonalAssistantHooks {
    const val APP = ConfigKeys.ASSISTANT_PACKAGE
    private const val SUPPORTED_VERSION = 2541910L
    const val ITEM = "$APP.widget.entity.ItemInfo"
    const val WIDGET_ITEM = "$APP.widget.iteminfo.AppWidgetItemInfo"

    fun install(module: XposedModule, loader: ClassLoader, config: HookConfig) {
        val startup = loader.loadClass("$APP.PAApplication").getDeclaredMethod("onCreate")
        module.hook(startup).setId("assistant_startup").intercept { chain ->
            val application = chain.thisObject as Application
            try {
                val version = application.packageManager.getPackageInfo(APP, 0).longVersionCode
                if (version == SUPPORTED_VERSION) {
                    runCatching { AssistantWidgetPicker.install(module, loader, config) }
                        .onSuccess { HookLog.i("Personal Assistant widget picker installed") }
                        .onFailure { HookLog.w("Assistant picker hook unavailable", it) }
                    runCatching { AssistantWidgetAppearance.install(module, loader, config) }
                        .onFailure { HookLog.w("Assistant appearance hooks unavailable", it) }
                } else {
                    HookUtils.logInfo(module, "Unsupported Personal Assistant version $version")
                }
            } catch (e: Exception) {
                HookLog.w("Personal Assistant version could not be checked", e)
            }
            chain.proceed()
        }
    }

    fun isStandardWidget(context: Context, component: ComponentName): Boolean {
        if (component.packageName == APP || component.packageName == ConfigKeys.MODULE_PACKAGE) return false
        return try {
            val metadata = context.packageManager.getReceiverInfo(
                component, PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
            ).metaData ?: return false
            metadata.getInt("android.appwidget.provider") != 0 && !metadata.getBoolean("miuiWidget")
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
