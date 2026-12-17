package com.louxuanchen.miuixwidget.hook

import android.content.SharedPreferences
import com.louxuanchen.miuixwidget.ConfigKeys

class HookConfig(private val prefs: SharedPreferences?) {

    private fun getBool(key: String, default: Boolean): Boolean = try {
        prefs?.getBoolean(key, default) ?: default
    } catch (_: Throwable) {
        default
    }

    private fun getInt(key: String, default: Int): Int = try {
        prefs?.getInt(key, default) ?: default
    } catch (_: Throwable) {
        default
    }

    private fun getFloat(key: String, default: Float): Float = try {
        prefs?.getFloat(key, default) ?: default
    } catch (_: Throwable) {
        default
    }

    val globalEnabled: Boolean get() = getBool(ConfigKeys.GLOBAL_ENABLED, true)
    val blurEnabled: Boolean get() = getBool(ConfigKeys.BLUR_ENABLED, true)
    val miuiWidgetMode: Boolean get() = getBool(ConfigKeys.MIUI_WIDGET_MODE, true)
    val stripBackground: Boolean get() = getBool(ConfigKeys.STRIP_BACKGROUND, true)
    val uniformRadius: Boolean get() = getBool(ConfigKeys.UNIFORM_RADIUS, true)
    val autoScale: Boolean get() = getBool(ConfigKeys.AUTO_SCALE, true)
    val refreshBridge: Boolean get() = getBool(ConfigKeys.REFRESH_BRIDGE, true)
    val radiusDp: Float get() = getFloat(ConfigKeys.RADIUS_DP, 26f).coerceIn(0f, 80f)
    val refreshIntervalMs: Int get() = getInt(ConfigKeys.REFRESH_INTERVAL, 60_000)

    val assistantEnabled: Boolean get() = getBool(ConfigKeys.ASSISTANT_ENABLED, true)
    val assistantStack: Boolean get() = getBool(ConfigKeys.ASSISTANT_STACK, true)
    val assistantRadius: Boolean get() = getBool(ConfigKeys.ASSISTANT_RADIUS, true)
    val assistantBlur: Boolean get() = getBool(ConfigKeys.ASSISTANT_BLUR, true)

    fun isPackageEnabled(packageName: String?, assistant: Boolean = false): Boolean {
        if (packageName.isNullOrEmpty()) return false
        if (packageName == ConfigKeys.MODULE_PACKAGE) return false
        val mode = getInt(ConfigKeys.appModeKey(packageName, assistant), ConfigKeys.MODE_INHERIT)
        return ConfigKeys.isWidgetEnabled(getBool(ConfigKeys.autoEnableKey(assistant), true), mode)
    }
}
