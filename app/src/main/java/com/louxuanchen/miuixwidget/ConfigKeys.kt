package com.louxuanchen.miuixwidget

object ConfigKeys {
    const val MODULE_PACKAGE = "io.github.ericfl1998.hyperwidgets"

    const val PREFS_NAME = "config"

    const val GLOBAL_ENABLED = "global_enabled"
    const val MIUI_WIDGET_MODE = "miui_widget_mode"
    const val BLUR_ENABLED = "blur_enabled"
    const val STRIP_BACKGROUND = "strip_background"
    const val UNIFORM_RADIUS = "uniform_radius"
    const val AUTO_SCALE = "auto_scale"
    const val REFRESH_BRIDGE = "refresh_bridge"
    const val RADIUS_DP = "radius_dp"
    const val REFRESH_INTERVAL = "refresh_interval_ms"

    const val APP_MODE_PREFIX = "app_mode_"
    const val MODE_INHERIT = 0
    const val MODE_ENABLE = 1
    const val MODE_DISABLE = 2

    const val MIUI_ACTION = "miui.appwidget.action.APPWIDGET_UPDATE"
    const val ACTION_APPWIDGET_UPDATE = "android.appwidget.action.APPWIDGET_UPDATE"

    const val ASSISTANT_PACKAGE = "com.miui.personalassistant"
    const val ASSISTANT_ENABLED = "assistant_enabled"
    const val ASSISTANT_STACK = "assistant_stack"
    const val ASSISTANT_RADIUS = "assistant_radius"
    const val ASSISTANT_BLUR = "assistant_blur"

    fun autoEnableKey(assistant: Boolean): String = if (assistant) ASSISTANT_ENABLED else GLOBAL_ENABLED

    fun appModeKey(packageName: String, assistant: Boolean = false): String =
        (if (assistant) "assistant_" else "") + APP_MODE_PREFIX + packageName

    fun isWidgetEnabled(automatic: Boolean, mode: Int): Boolean = automatic || mode == MODE_ENABLE
}
