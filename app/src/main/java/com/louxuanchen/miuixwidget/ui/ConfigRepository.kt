package com.louxuanchen.miuixwidget.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.louxuanchen.miuixwidget.ConfigKeys
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object ConfigRepository {
    private lateinit var local: SharedPreferences
    private lateinit var pending: SharedPreferences
    private var remote: SharedPreferences? = null
    private var boundService: XposedService? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val syncLock = Mutex()

    var serviceBound by mutableStateOf(false)
        private set
    var hasPendingChanges by mutableStateOf(false)
        private set
    private var revision by mutableStateOf(0)

    private val listener = object : XposedServiceHelper.OnServiceListener {
        override fun onServiceBind(service: XposedService) {
            scope.launch {
                boundService = service
                remote = try {
                    service.getRemotePreferences(ConfigKeys.PREFS_NAME)
                } catch (_: Exception) {
                    null
                }
                serviceBound = remote != null
                revision++
                syncPending()
            }
        }

        override fun onServiceDied(service: XposedService) {
            scope.launch {
                if (boundService !== service) return@launch
                boundService = null
                remote = null
                serviceBound = false
                revision++
            }
        }
    }

    fun init(context: Context) {
        if (::local.isInitialized) return
        local = context.getSharedPreferences(ConfigKeys.PREFS_NAME, Context.MODE_PRIVATE)
        pending = context.getSharedPreferences("pending_widget_policy", Context.MODE_PRIVATE)
        hasPendingChanges = pending.all.isNotEmpty()
        XposedServiceHelper.registerListener(listener)
    }

    fun bump() {
        revision++
        syncPending()
    }

    fun autoEnableAll(assistant: Boolean) = read(ConfigKeys.autoEnableKey(assistant), true)
    fun blurEnabled() = read(ConfigKeys.BLUR_ENABLED, true)
    fun autoScale() = read(ConfigKeys.AUTO_SCALE, true)
    fun miuiWidgetMode() = read(ConfigKeys.MIUI_WIDGET_MODE, true)

    fun assistantStack() = read(ConfigKeys.ASSISTANT_STACK, true)
    fun assistantRadius() = read(ConfigKeys.ASSISTANT_RADIUS, true)
    fun assistantBlur() = read(ConfigKeys.ASSISTANT_BLUR, true)

    fun isAppEnabled(packageName: String, assistant: Boolean): Boolean = ConfigKeys.isWidgetEnabled(
        autoEnableAll(assistant), read(ConfigKeys.appModeKey(packageName, assistant), ConfigKeys.MODE_INHERIT),
    )

    fun setBool(key: String, value: Boolean) = queue(key, value)
    fun setAppMode(packageName: String, mode: Int, assistant: Boolean) =
        queue(ConfigKeys.appModeKey(packageName, assistant), mode)

    private inline fun <reified T : Any> read(key: String, default: T): T {
        @Suppress("UNUSED_VARIABLE") val tick = revision
        val preferences = if (pending.contains(key)) pending else remote ?: local
        return when (default) {
            is Boolean -> preferences.getBoolean(key, default) as T
            is Int -> preferences.getInt(key, default) as T
            else -> default
        }
    }

    private fun queue(key: String, value: Any) {
        pending.edit().putSetting(key, value).apply()
        hasPendingChanges = true
        revision++
        syncPending()
    }

    private fun syncPending() {
        scope.launch {
            syncLock.withLock {
                val target = remote ?: return@withLock
                val changes = pending.all
                if (changes.isEmpty()) return@withLock
                val committed = withContext(Dispatchers.IO) {
                    try {
                        val editor = target.edit()
                        changes.forEach { (key, value) -> editor.putSetting(key, value) }
                        editor.commit()
                    } catch (_: Exception) {
                        false
                    }
                }
                if (!committed || remote !== target) return@withLock
                val current = pending.all
                val pendingEditor = pending.edit()
                val localEditor = local.edit()
                changes.forEach { (key, value) ->
                    localEditor.putSetting(key, value)
                    if (current[key] == value) pendingEditor.remove(key)
                }
                localEditor.apply()
                pendingEditor.apply()
                hasPendingChanges = pending.all.isNotEmpty()
                revision++
            }
        }
    }

    private fun SharedPreferences.Editor.putSetting(key: String, value: Any?): SharedPreferences.Editor = when (value) {
        is Boolean -> putBoolean(key, value)
        is Int -> putInt(key, value)
        else -> error("Unsupported widget policy setting: $key")
    }
}
