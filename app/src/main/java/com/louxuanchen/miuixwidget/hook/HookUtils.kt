package com.louxuanchen.miuixwidget.hook

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.Bundle
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method

internal object HookLog {
    private const val TAG = "MiuixWidgetEnhance"

    fun i(msg: String) {
        try {
            Log.i(TAG, msg)
        } catch (_: Throwable) {
        }
    }

    fun w(msg: String, t: Throwable? = null) {
        try {
            if (t != null) Log.w(TAG, msg, t) else Log.w(TAG, msg)
        } catch (_: Throwable) {
        }
    }

    fun e(msg: String, t: Throwable? = null) {
        try {
            if (t != null) Log.e(TAG, msg, t) else Log.e(TAG, msg)
        } catch (_: Throwable) {
        }
    }
}

internal object HookUtils {

    fun logInfo(module: XposedModule, msg: String) {
        try {
            module.log(Log.INFO, "MiuixWidgetEnhance", msg)
        } catch (_: Throwable) {
            HookLog.i(msg)
        }
    }

    fun install(module: XposedModule, method: Method, id: String, hooker: (XposedInterface.Chain) -> Any?) {
        try {
            module.hook(method)
                .setId(id)
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .intercept(object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        return try {
                            hooker(chain)
                        } catch (t: Throwable) {
                            HookLog.w("hook failed: $id", t)
                            chain.proceed()
                        }
                    }
                })
            HookLog.i("hooked $id -> ${method.declaringClass.name}.${method.name}(${method.parameterTypes.joinToString(",") { it.simpleName }})")
        } catch (t: Throwable) {
            HookLog.w("failed to hook $id on ${method.declaringClass.name}.${method.name}", t)
        }
    }

    fun findContextField(obj: Any?): Context? {
        if (obj == null) return null
        var clazz: Class<*>? = obj.javaClass
        while (clazz != null && clazz != Any::class.java) {
            try {
                for (field in clazz.declaredFields) {
                    if (Context::class.java.isAssignableFrom(field.type)) {
                        field.isAccessible = true
                        val value = field.get(obj)
                        if (value is Context) return value
                    }
                }
            } catch (_: Throwable) {
            }
            clazz = clazz.superclass
        }
        return null
    }

    fun systemContext(classLoader: ClassLoader): Context? {
        try {
            val at = Class.forName("android.app.ActivityThread", false, classLoader)
            val current = at.getMethod("currentActivityThread").invoke(null) ?: return null
            val method = try {
                at.getMethod("getSystemContext")
            } catch (_: Throwable) {
                at.getDeclaredMethod("getSystemContext").also { it.isAccessible = true }
            }
            val ctx = method.invoke(current)
            if (ctx is Context) return ctx
        } catch (_: Throwable) {
        }
        return null
    }

    fun isAppWidgetProvider(info: ActivityInfo): Boolean {
        if (info.permission == "android.permission.BIND_APPWIDGET") return true
        val metadata = info.metaData ?: return false
        return metadata.containsKey("android.appwidget.provider") ||
            metadata.containsKey("miuiWidget") ||
            metadata.containsKey("supportBackgroundBlur") ||
            metadata.containsKey("miuiAutoScale")
    }

    fun injectMetaData(info: ActivityInfo?, cfg: HookConfig) {
        if (info == null) return
        val packageName = info.packageName ?: return
        if (!cfg.isPackageEnabled(packageName)) return
        if (!isAppWidgetProvider(info)) return
        try {
            val original = info.metaData
            val bundle = if (original != null) Bundle(original) else Bundle()
            bundle.putBoolean("miuiWidget", true)
            bundle.putBoolean("miuiAutoScale", cfg.autoScale)
            bundle.putBoolean("supportBackgroundBlur", cfg.blurEnabled)
            if (cfg.refreshBridge) {
                bundle.putString("miuiWidgetRefresh", com.louxuanchen.miuixwidget.ConfigKeys.ACTION_APPWIDGET_UPDATE)
                bundle.putInt("miuiWidgetRefreshMinInterval", cfg.refreshIntervalMs)
            } else {
                bundle.remove("miuiWidgetRefresh")
                bundle.remove("miuiWidgetRefreshMinInterval")
            }
            info.metaData = bundle
        } catch (t: Throwable) {
            HookLog.w("injectMetaData failed for $packageName", t)
        }
    }

    fun injectResolveInfos(result: Any?, cfg: HookConfig) {
        if (result !is List<*>) return
        for (item in result) {
            try {
                val info = (item as? ResolveInfo)?.activityInfo
                if (info != null) injectMetaData(info, cfg)
            } catch (_: Throwable) {
            }
        }
    }
}
