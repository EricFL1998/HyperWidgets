package com.louxuanchen.miuixwidget

import com.louxuanchen.miuixwidget.hook.HookConfig
import com.louxuanchen.miuixwidget.hook.HookUtils
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks
import com.louxuanchen.miuixwidget.hook.WidgetPolicyBridge
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

class XposedEntry : XposedModule() {
    private var processName: String? = null

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        processName = param.processName
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (param.packageName != ConfigKeys.ASSISTANT_PACKAGE || processName != param.packageName) return
        try {
            val preferences = getRemotePreferences(ConfigKeys.PREFS_NAME)
            PersonalAssistantHooks.install(this, param.classLoader, HookConfig(preferences))
        } catch (e: Exception) {
            HookUtils.logInfo(this, "Personal Assistant hooks unavailable: $e")
        }
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        val preferences = try {
            getRemotePreferences(ConfigKeys.PREFS_NAME)
        } catch (e: Exception) {
            HookUtils.logInfo(this, "Widget policy bridge unavailable: $e")
            return
        }
        WidgetPolicyBridge.install(this, param.classLoader, HookConfig(preferences))
    }
}
