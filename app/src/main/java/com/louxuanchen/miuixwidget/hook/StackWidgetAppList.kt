package com.louxuanchen.miuixwidget.hook

import android.app.Activity
import android.content.Context
import android.os.Bundle
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.APP
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap

internal object StackWidgetAppList {
    private const val APP_CARD = 20
    private const val APP_TITLE = 34
    private const val DIVIDER = 35

    private class Page(activity: Activity, val apps: Map<String, List<AssistantWidgetCandidate>>) {
        val activity = WeakReference(activity)
        @Volatile var officialApps = emptySet<String>()
    }

    fun install(
        module: XposedModule,
        loader: ClassLoader,
        version: AssistantVersion,
        collect: (Activity) -> List<AssistantWidgetCandidate>,
        openDetails: (Any, String, Boolean) -> Boolean,
    ) {
        val stack = "$APP.picker.business.stackedit"
        val fragment = loader.loadClass("$stack.fragment.PickerStackAddFragment")
        val model = loader.loadClass("$stack.viewmodel.PickerStackAddViewModel")
        val callback = loader.loadClass("${model.name}\$AddStackResponseCallback")
        val callbackModel = callback.getDeclaredField("this\$0").apply { isAccessible = true }
        val getViewModel = fragment.getMethod("getViewModel")
        val getActivity = fragment.getMethod("getActivity")
        val getCallback = model.getDeclaredField("mResponseCallback").apply { isAccessible = true }
        val complete = callback.getMethod("onLoadComplete", List::class.java)
        val card = loader.loadClass("$APP.picker.core.bean.Card")
        val getCardType = card.getMethod("getCardType")
        val getEntity = card.getMethod("getCardContentEntity")
        val newCard = card.getConstructor()
        val setCardType = card.getMethod("setCardType", Int::class.javaPrimitiveType)
        val setEntity = card.getMethod("setCardContentEntity", Any::class.java)
        val divider = loader.loadClass("$APP.picker.bean.cards.DividerEntity").getConstructor(Int::class.javaPrimitiveType)
        val title = loader.loadClass("$APP.picker.bean.cards.AppListTitleEntity").getConstructor(Int::class.javaPrimitiveType)
        val appEntity = loader.loadClass("$APP.picker.bean.cards.SearchAppEntity")
        val getContent = appEntity.getMethod("getCardContentList")
        val setLocation = appEntity.getMethod("setItemLocation", Int::class.javaObjectType)
        val getExpanded = loader.loadClass("$APP.picker.bean.content.SearchAppContentEntity").getMethod("getExpandContent")
        val getPackage = getExpanded.returnType.getMethod("getAppPackage")
        val convertApps = model.getDeclaredMethod("displayAppDataToSearchEntity", List::class.java).apply { isAccessible = true }
        val base = loader.loadClass("$APP.picker.fragment.BasicFragment")
        val navigateApp = loader.loadClass("$APP.picker.util.${version.pickerNavigator}")
            .getDeclaredMethod("b", Context::class.java, base,
            String::class.java, String::class.java, Int::class.javaPrimitiveType)
        val rows = WidgetAppRows(loader)
        val pages = Collections.synchronizedMap(WeakHashMap<Any, Page>())

        fun appPackage(item: Any): String? {
            if (getCardType.invoke(item) != APP_CARD) return null
            val entity = getEntity.invoke(item) ?: return null
            if (!appEntity.isInstance(entity)) return null
            val content = (getContent.invoke(entity) as? List<*>)?.firstOrNull() ?: return null
            val expanded = getExpanded.invoke(content) ?: return null
            return getPackage.invoke(expanded) as? String
        }

        module.hook(fragment.getMethod("onCreate", Bundle::class.java))
            .setId("stack_widget_catalog_page").intercept { chain ->
                val result = chain.proceed()
                runCatching {
                    val activity = getActivity.invoke(chain.thisObject) as? Activity ?: return@runCatching
                    val viewModel = getViewModel.invoke(chain.thisObject) ?: return@runCatching
                    val response = getCallback.get(viewModel) ?: return@runCatching
                    val apps = collect(activity).groupBy { it.info.provider.packageName }
                    if (apps.isNotEmpty()) pages[response] = Page(activity, apps)
                }.onFailure { HookLog.w("Unable to prepare the stack widget catalog", it) }
                result
            }

        module.hook(complete).setId("stack_widget_catalog_cards").intercept { chain ->
            val response = chain.thisObject
            val combined = runCatching {
                val page = pages[response] ?: return@runCatching null
                val activity = page.activity.get() ?: return@runCatching null
                val original = (chain.args[0] as? List<*>)?.filterNotNull().orEmpty()
                val official = original.mapNotNull(::appPackage)
                page.officialApps = official.toSet()
                val extra = rows.create(activity, page.apps.filterKeys { it !in page.officialApps })
                if (extra.isEmpty()) return@runCatching null
                val added = convertApps.invoke(callbackModel.get(response), extra) as List<*>
                added.filterNotNull().forEachIndexed { i, value ->
                    setLocation.invoke(getEntity.invoke(value), official.size + i + 1)
                }
                val headers = if (original.any { getCardType.invoke(it) == APP_TITLE }) emptyList() else listOf(
                    newCard.newInstance().also {
                        setCardType.invoke(it, DIVIDER)
                        setEntity.invoke(it, divider.newInstance(DIVIDER))
                    },
                    newCard.newInstance().also {
                        setCardType.invoke(it, APP_TITLE)
                        setEntity.invoke(it, title.newInstance(APP_TITLE))
                    },
                )
                HookLog.i("Native stack widget catalog: local=${added.size}, official=${official.size}")
                original + headers + added
            }.onFailure { HookLog.w("Unable to extend the HyperOS stack list", it) }.getOrNull()
            if (combined == null) chain.proceed() else chain.proceed(arrayOf(combined))
        }

        for (failure in listOf("onLoadEmpty", "onNetError")) {
            module.hook(callback.getMethod(failure)).setId("stack_widget_catalog_$failure").intercept { chain ->
                val response = chain.thisObject
                if (pages[response]?.activity?.get() == null) chain.proceed()
                else complete.invoke(response, emptyList<Any>())
            }
        }

        module.hook(navigateApp).setId("stack_widget_catalog_open").intercept { chain ->
            val handled = runCatching {
                val pageFragment = chain.args[1]
                val pkg = chain.args[2] as? String ?: return@runCatching false
                if (!fragment.isInstance(pageFragment)) return@runCatching false
                val viewModel = getViewModel.invoke(pageFragment) ?: return@runCatching false
                val page = pages[getCallback.get(viewModel)] ?: return@runCatching false
                if (pkg !in page.apps) return@runCatching false
                openDetails(checkNotNull(pageFragment), pkg, pkg in page.officialApps)
            }.onFailure { HookLog.w("Unable to open stack widget previews", it) }.getOrDefault(false)
            if (handled) true else chain.proceed()
        }
    }
}
