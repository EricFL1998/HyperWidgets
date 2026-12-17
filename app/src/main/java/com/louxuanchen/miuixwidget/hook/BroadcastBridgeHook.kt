package com.louxuanchen.miuixwidget.hook

import android.appwidget.AppWidgetManager
import android.content.Intent
import com.louxuanchen.miuixwidget.ConfigKeys
import io.github.libxposed.api.XposedModule

internal object BroadcastBridgeHook {

    private val candidateClasses = listOf(
        "com.android.server.am.ActivityManagerService",
        "com.android.server.am.BroadcastController",
    )

    fun install(module: XposedModule, classLoader: ClassLoader, cfg: HookConfig) {
        val visited = HashSet<String>()
        for (className in candidateClasses) {
            val clazz = try {
                Class.forName(className, false, classLoader)
            } catch (_: Throwable) {
                continue
            }
            for (method in clazz.declaredMethods) {
                val name = method.name
                val relevantName = when (className) {
                    "com.android.server.am.ActivityManagerService" ->
                        name == "broadcastIntent" || name == "broadcastIntentWithFeature"
                    else ->
                        name.contains("broadcastIntent", ignoreCase = true) ||
                            name.startsWith("sendBroadcast", ignoreCase = true)
                }
                if (!relevantName) continue
                val intentIndex = method.parameterTypes.indexOfFirst { it == Intent::class.java }
                if (intentIndex < 0) continue
                val id = "ams_${clazz.simpleName}_${name}_${method.parameterTypes.size}"
                if (!visited.add(id)) continue
                HookUtils.install(module, method, id) { chain ->
                    val args = ArrayList(chain.args)
                    val intent = args.getOrNull(intentIndex) as? Intent
                    if (intent != null && intent.action == ConfigKeys.MIUI_ACTION && cfg.refreshBridge) {
                        val targetPackage = intent.component?.packageName ?: try {
                            intent.getPackage()
                        } catch (_: Throwable) {
                            null
                        }
                        if (targetPackage == null || cfg.isPackageEnabled(targetPackage)) {
                            val forwarded = Intent(intent)
                            forwarded.action = ConfigKeys.ACTION_APPWIDGET_UPDATE
                            if (!forwarded.hasExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)) {
                                val single = forwarded.getIntExtra("appWidgetId", -1)
                                if (single != -1) {
                                    forwarded.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(single))
                                } else {
                                    val miuiSingle = forwarded.getIntExtra("miuiDeliveryWidgetId", -1)
                                    if (miuiSingle != -1) {
                                        forwarded.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(miuiSingle))
                                    }
                                }
                            }
                            args[intentIndex] = forwarded
                            return@install chain.proceed(args.toTypedArray())
                        }
                    }
                    chain.proceed()
                }
            }
        }
    }
}
