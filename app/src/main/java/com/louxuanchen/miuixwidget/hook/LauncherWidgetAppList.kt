package com.louxuanchen.miuixwidget.hook

import android.app.Activity
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.APP
import io.github.libxposed.api.XposedModule
import java.util.WeakHashMap

internal object LauncherWidgetAppList {
    private const val CLASSIC_ENTRY = "classic_widget_entry"

    fun install(
        module: XposedModule,
        loader: ClassLoader,
        isWidgetList: (Activity) -> Boolean,
        collect: (Activity, String?, Int?) -> List<AssistantWidgetCandidate>,
        openDetails: (Any, String, Boolean) -> Boolean,
    ) {
        val fragmentType = loader.loadClass("$APP.picker.business.list.fragment.PickerAppListFragment")
        val appRows = WidgetAppRows(loader)
        val adapterType = loader.loadClass("$APP.picker.business.list.adapter.PickerAppListAdapter")
        val getActivity = fragmentType.getMethod("getPickerActivity")
        val getAdapter = fragmentType.getMethod("getMPickerListAdapter")
        val getModel = fragmentType.getMethod("getMPickerListViewModel")
        val getData = getModel.returnType.getMethod("getMData")
        val submit = adapterType.getMethod("submitList", List::class.java)
        val catalogs = WeakHashMap<Any, Map<String, List<AssistantWidgetCandidate>>>()

        fun catalog(fragment: Any, activity: Activity) = catalogs.getOrPut(fragment) {
            collect(activity, null, null).groupBy { it.info.provider.packageName }
        }

        fun render(fragment: Any, activity: Activity, original: List<*>): List<*> {
            val variants = catalog(fragment, activity)
            if (variants.isEmpty()) return original
            val official = original.filterNotNull().map(appRows::packageName).toSet()
            val added = appRows.create(activity, variants.filterKeys { it !in official })
            if (added.isEmpty()) return original
            val footer = original.indexOfFirst { it != null && appRows.packageName(it) == CLASSIC_ENTRY }
            val insertAt = if (footer < 0) original.size else footer
            return original.take(insertAt) + added + original.drop(insertAt)
        }

        module.hook(fragmentType.getMethod("setAdapterData", List::class.java))
            .setId("launcher_android_widget_apps").intercept { chain ->
                val rows = runCatching {
                    val fragment = checkNotNull(chain.thisObject)
                    val activity = getActivity.invoke(fragment) as? Activity ?: return@runCatching null
                    if (!isWidgetList(activity)) return@runCatching null
                    render(fragment, activity, chain.args[0] as List<*>)
                }.onFailure { HookLog.w("Could not extend the launcher widget app catalog", it) }.getOrNull()
                if (rows == null) chain.proceed() else chain.proceed(arrayOf<Any?>(rows))
            }

        for (method in listOf("onAllDataLoaded", "showEmpty")) {
            module.hook(fragmentType.getMethod(method)).setId("launcher_android_widget_apps_$method").intercept { chain ->
                val fragment = checkNotNull(chain.thisObject)
                val state = runCatching {
                    val activity = getActivity.invoke(fragment) as? Activity ?: return@runCatching null
                    if (!isWidgetList(activity)) return@runCatching null
                    val model = getModel.invoke(fragment)
                    val rows = getData.invoke(model) as List<*>
                    val adapter = getAdapter.invoke(fragment)
                    submit.invoke(adapter, rows)
                    Triple(activity, rows, adapter)
                }.onFailure { HookLog.w("Launcher widget app catalog refresh unavailable", it) }.getOrNull()
                val result = chain.proceed()
                if (state != null) runCatching {
                    val (activity, rows, adapter) = state
                    submit.invoke(adapter, render(fragment, activity, rows))
                }.onFailure { HookLog.w("Launcher widget app catalog refresh failed", it) }
                result
            }
        }

        module.hook(fragmentType.getMethod("onItemClick", Int::class.javaPrimitiveType, appRows.type))
            .setId("launcher_android_widget_app_open").intercept { chain ->
                val fragment = checkNotNull(chain.thisObject)
                val row = chain.args[1]
                val handled = runCatching {
                    val activity = getActivity.invoke(fragment) as? Activity ?: return@runCatching false
                    if (!isWidgetList(activity)) return@runCatching false
                    val pkg = appRows.packageName(row)
                    if (pkg !in catalog(fragment, activity)) return@runCatching false
                    val original = getData.invoke(getModel.invoke(fragment)) as List<*>
                    openDetails(fragment, pkg, original.any { it != null && appRows.packageName(it) == pkg })
                }.onFailure { HookLog.w("Could not open app widgets", it) }.getOrDefault(false)
                if (handled) null else chain.proceed()
            }
    }
}
