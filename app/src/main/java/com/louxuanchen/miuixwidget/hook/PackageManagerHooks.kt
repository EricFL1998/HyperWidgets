package com.louxuanchen.miuixwidget.hook

import android.content.ComponentName
import android.content.pm.ActivityInfo
import io.github.libxposed.api.XposedModule

internal object PackageManagerHooks {

    private val candidateClasses = listOf(
        "com.android.server.pm.PackageManagerService",
        "com.android.server.pm.ComputerEngine",
    )

    fun install(module: XposedModule, classLoader: ClassLoader, cfg: HookConfig) {
        for (className in candidateClasses) {
            val clazz = try {
                Class.forName(className, false, classLoader)
            } catch (_: Throwable) {
                continue
            }
            for (method in clazz.declaredMethods) {
                try {
                    val params = method.parameterTypes
                    if (method.name.startsWith("getReceiverInfo") &&
                        method.returnType == ActivityInfo::class.java &&
                        params.any { it == ComponentName::class.java }
                    ) {
                        HookUtils.install(module, method, "pms_${clazz.simpleName}_${method.name}_${params.size}") { chain ->
                            val result = chain.proceed()
                            if (result is ActivityInfo) {
                                HookUtils.injectMetaData(result, cfg)
                            }
                            result
                        }
                    } else if (method.name == "queryIntentReceivers" &&
                        List::class.java.isAssignableFrom(method.returnType)
                    ) {
                        HookUtils.install(module, method, "pms_${clazz.simpleName}_queryIntentReceivers_${params.size}") { chain ->
                            val result = chain.proceed()
                            HookUtils.injectResolveInfos(result, cfg)
                            result
                        }
                    }
                } catch (t: Throwable) {
                    HookLog.w("PackageManagerHooks inspect failed: ${method.name}", t)
                }
            }
        }
    }
}
