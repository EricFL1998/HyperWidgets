package com.louxuanchen.miuixwidget.hook

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.louxuanchen.miuixwidget.ConfigKeys
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method

internal object WidgetPolicyBridge {
    private const val LAUNCHER = "com.miui.home"
    private const val POLICY_KEY = "com.louxuanchen.miuixwidget.policy"
    private const val POLICY_VERSION = 0x57550100
    private const val FEATURE_BLUR = 1
    private const val FEATURE_AUTO_SCALE = 2
    private const val FEATURE_MIUI_WIDGET = 4
    private const val PROVIDER_METADATA = "android.appwidget.provider"

    fun install(module: XposedModule, loader: ClassLoader, config: HookConfig) {
        val methods = listOf(
            "com.android.server.pm.IPackageManagerBase",
            "com.android.server.pm.PackageManagerService\$IPackageManagerImpl",
            "com.android.server.pm.PackageManagerService",
        ).mapNotNull { receiverInfoMethod(loader, it) }

        methods.forEach { method ->
            module.hook(method)
                .setId("widget_policy_${method.declaringClass.simpleName}_${method.parameterTypes[1].name}")
                .intercept { chain ->
                    val result = chain.proceed()
                    if (result is ActivityInfo) {
                        try {
                            attachPolicy(result, loader, config)
                        } catch (e: Exception) {
                            HookLog.w("Widget policy could not be attached", e)
                            result
                        }
                    } else {
                        result
                    }
                }
        }
        HookUtils.logInfo(module, "Widget policy bridge installed on ${methods.size} entry points")
    }

    private fun receiverInfoMethod(loader: ClassLoader, className: String): Method? {
        val type = try {
            Class.forName(className, false, loader)
        } catch (_: ClassNotFoundException) {
            return null
        }
        return type.declaredMethods.firstOrNull { method ->
            val params = method.parameterTypes
            method.name == "getReceiverInfo" && method.returnType == ActivityInfo::class.java &&
                params.size == 3 && params[0] == ComponentName::class.java &&
                (params[1] == Long::class.javaPrimitiveType || params[1] == Int::class.javaPrimitiveType) &&
                params[2] == Int::class.javaPrimitiveType
        }
    }

    private fun attachPolicy(info: ActivityInfo, loader: ClassLoader, config: HookConfig): ActivityInfo {
        val caller = Binder.getCallingUid()
        if (caller < Process.FIRST_APPLICATION_UID || Binder.getCallingPid() == Process.myPid()) return info
        val metadata = info.metaData ?: return info
        val hadPolicy = metadata.containsKey(POLICY_KEY)
        if (!hadPolicy && metadata.getInt(PROVIDER_METADATA) == 0) return info
        val packageManager = HookUtils.systemContext(loader)?.packageManager ?: return info
        val packages = packageManager.getPackagesForUid(caller) ?: return info
        if (packages.size != 1 || packages[0] != LAUNCHER) return info

        val copy = ActivityInfo(info)
        copy.metaData = Bundle(metadata).apply { remove(POLICY_KEY) }
        val isMiuiWidget = metadata.getBoolean("miuiWidget", false)
        if (metadata.getInt(PROVIDER_METADATA) == 0 || isMiuiWidget || !config.isPackageEnabled(info.packageName)) {
            return if (hadPolicy) copy else info
        }
        var policy = POLICY_VERSION
        if (config.blurEnabled) policy = policy or FEATURE_BLUR
        if (config.autoScale) policy = policy or FEATURE_AUTO_SCALE
        if (config.miuiWidgetMode) policy = policy or FEATURE_MIUI_WIDGET
        copy.metaData.putInt(POLICY_KEY, policy)
        return copy
    }
}
