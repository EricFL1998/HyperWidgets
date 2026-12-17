package com.louxuanchen.miuixwidget.hook

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Process
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.APP
import io.github.libxposed.api.XposedModule

internal class AssistantWidgetPicker private constructor(
    private val loader: ClassLoader,
    private val config: HookConfig,
    private val version: AssistantVersion,
) {
    private val activityType = loader.loadClass("$APP.picker.business.home.pages.PickerHomeActivity")
    private val openSource = activityType.getMethod("getOpenSource")
    private val stackType = loader.loadClass("$APP.picker.business.stackedit.StackState")
    private val stackInstance = stackType.getField("INSTANCE").get(null)
    private val inStackEdit = stackType.getMethod("isStackEdit")
    private val stackStyle = stackType.getMethod("getCardStyle")
    private val stackId = stackType.getMethod("getStackId")
    private val launchActivity = loader.loadClass("$APP.utils.${version.activityUtils}")
        .getMethod("k", Context::class.java, Intent::class.java)
    private val cellConfig = loader.loadClass("i6.a")
    private val cellWidth = cellConfig.getField("a")
    private val cellHeight = cellConfig.getField("b")
    private val cellPadding = cellConfig.getField("f")
    private val compactGrid = loader.loadClass("$APP.utils.s").getMethod("B")

    private fun install(module: XposedModule) {
        runCatching { AssistantWidgetHomeEntry.install(module, loader, ::launchFromHome) }
            .onFailure { HookLog.w("Assistant home entry hook unavailable", it) }
        val details = NativeWidgetDetails(loader, version)
        details.install(module) { activity, pkg ->
            if (!isWidgetAppList(activity)) emptyList()
            else if (isStack()) collectStackCandidates(activity, pkg)
            else collectCandidates(activity, pkg, null)
        }
        runCatching {
            LauncherWidgetAppList.install(module, loader, ::isWidgetAppList, { activity ->
                if (isStack()) collectStackCandidates(activity, null) else collectCandidates(activity, null, null)
            }, details::open)
        }.onFailure { HookLog.w("Widget app catalog unavailable", it) }
        runCatching {
            StackWidgetAppList.install(module, loader, version, { collectStackCandidates(it, null) }, details::open)
        }.onFailure { HookLog.w("Widget stack catalog unavailable", it) }
    }

    private fun collectStackCandidates(activity: Activity, pkg: String?): List<AssistantWidgetCandidate> {
        val source = openSource.invoke(activity) as Int
        if (!isStack() || !canOpenFrom(source, stacking = true) || (stackId.invoke(stackInstance) as Int) < 0) {
            return emptyList()
        }
        val style = stackStyle.invoke(stackInstance) as? Int ?: return emptyList()
        return collectCandidates(activity, pkg, style)
    }

    private fun launchFromHome(context: Context): Boolean {
        val intent = Intent(context, activityType)
            .putExtra("openSource", ASSISTANT_SOURCE)
            .putExtra("picker_tip_source", 9)
            .putExtra("picker_home_tip_source", 1)
        return launchActivity.invoke(null, context, intent) == true
    }

    private fun isWidgetAppList(activity: Activity): Boolean {
        val source = openSource.invoke(activity) as Int
        return canOpenFrom(source, stacking = isStack())
    }

    private fun collectCandidates(activity: Activity, packageName: String?, requiredStyle: Int?): List<AssistantWidgetCandidate> {
        val source = openSource.invoke(activity) as Int
        val pm = activity.packageManager
        val appLabels = mutableMapOf<String, String>()
        val metrics = activity.resources.displayMetrics
        val fallbackCell = (metrics.widthPixels / 4).coerceAtLeast(1)
        val grid = AssistantWidgetGrid(
            cellWidth.getInt(null).takeIf { it > 0 } ?: fallbackCell,
            cellHeight.getInt(null).takeIf { it > 0 } ?: fallbackCell,
            cellPadding.getInt(null).coerceAtLeast(0), compactGrid.invoke(null) == true,
        )
        val manager = AppWidgetManager.getInstance(activity)
        val providers = if (packageName == null) manager.installedProviders
            else manager.getInstalledProvidersForPackage(packageName, Process.myUserHandle())
        return providers.mapNotNull { info ->
            val component = info.provider ?: return@mapNotNull null
            if (info.profile != Process.myUserHandle() ||
                !config.isPackageEnabled(component.packageName, assistant = source == ASSISTANT_SOURCE) ||
                !PersonalAssistantHooks.isStandardWidget(activity, component)) return@mapNotNull null
            if (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER != 0) return@mapNotNull null
            if (info.configure != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL == 0) return@mapNotNull null
            val width = if (requiredStyle != null && info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0 && info.minResizeWidth > 0)
                info.minResizeWidth else info.minWidth
            val height = if (requiredStyle != null && info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0 && info.minResizeHeight > 0)
                info.minResizeHeight else info.minHeight
            val size = grid.choose(width, height, info.targetCellWidth, info.targetCellHeight, requiredStyle) ?: return@mapNotNull null
            val label = info.loadLabel(pm).orEmpty().ifBlank { component.shortClassName }
            val app = appLabels.getOrPut(component.packageName) {
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(component.packageName, 0)).toString() }
                    .getOrDefault(component.packageName)
            }
            AssistantWidgetCandidate(info, size.style, size.columns, size.rows, size.width, size.height, label, app)
        }
    }

    private fun canOpenFrom(source: Int, stacking: Boolean) = when (source) {
        ASSISTANT_SOURCE -> !stacking || config.assistantStack
        LAUNCHER_SOURCE -> !stacking || config.miuiWidgetMode
        else -> false
    }

    private fun isStack() = inStackEdit.invoke(stackInstance) == true

    companion object {
        private const val ASSISTANT_SOURCE = 1
        private const val LAUNCHER_SOURCE = 2

        fun install(module: XposedModule, loader: ClassLoader, config: HookConfig, version: AssistantVersion) {
            AssistantWidgetPicker(loader, config, version).install(module)
        }
    }
}
