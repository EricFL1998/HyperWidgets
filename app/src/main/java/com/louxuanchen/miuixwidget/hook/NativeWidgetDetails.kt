package com.louxuanchen.miuixwidget.hook

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Bundle
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.APP
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.WIDGET_ITEM
import io.github.libxposed.api.XposedModule
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap

internal class NativeWidgetDetails(loader: ClassLoader, version: AssistantVersion) {
    private val base = loader.loadClass("$APP.picker.fragment.BasicFragment")
    private val navigator = base.getMethod("getFragmentNavigator")
    private val navigate = navigator.returnType.getMethod("e", base, Bundle::class.java)
    private val getPickerActivity = base.getMethod("getPickerActivity")
    private val getOpenSource = base.getMethod("getOpenSource")
    private val detail = loader.loadClass("$DETAIL.PickerDetailFragment")
    private val getModel = detail.getMethod("getMPickerDetailViewModel\$app_release")
    private val model = getModel.returnType
    private val widget = loader.loadClass("$DETAIL.bean.PickerDetailResponseWidget")
    private val response = loader.loadClass("$DETAIL.bean.PickerDetailResponse")
    private val wrapper = loader.loadClass("$DETAIL.bean.PickerDetailResponseWrapper")
    private val string = String::class.java
    private val int = Int::class.javaPrimitiveType
    private val bool = Boolean::class.javaPrimitiveType
    private val newWidget = widget.getConstructor(string, string, string, string, string, int, int, int,
        List::class.java, int, bool, Bundle::class.java)
    private val newResponse = response.getConstructor(string, string, int, int, int, string, string,
        string, string, int, string, string, string, string, string,
        loader.loadClass("$DETAIL.bean.PickerDetailTipStr"), loader.loadClass("$DETAIL.bean.PickerDetailSupperAppInfo"),
        widget, loader.loadClass("$DETAIL.bean.PickerDetailResponseMaml"), java.lang.Long::class.java,
        loader.loadClass("miui.drm.DrmManager\$DrmResult"))
    private val newWrapper = wrapper.getConstructor(List::class.java, string, string, string, int, string)
    private val setLocalAppIcon = wrapper.getMethod("setLocalAppIcon", Drawable::class.java)
    private val getRows = wrapper.getMethod("getPickerDetailResponses")
    private val getRowPackage = response.getMethod("getAppPackage")
    private val getRowAppName = response.getMethod("getAppName")
    private val copyWrapper = wrapper.getDeclaredMethod("copy\$default", wrapper, List::class.java,
        string, string, string, int, string, string, string, string, string,
        loader.loadClass("$DETAIL.bean.PickerDetailTipStr"), ArrayList::class.java, bool, int,
        Drawable::class.java, bool, java.lang.Long::class.java, bool, bool, int, Any::class.java)
    private val setPay = response.getMethod("setPay", bool)
    private val getWidget = response.getMethod("getWidgetImplInfo")
    private val getProvider = widget.getMethod("getWidgetProviderName")
    private val getPreviewUrl = widget.getMethod("getLightPreviewUrl")
    private val success = model.getDeclaredMethod("requestPickerDetailDataSuccess", wrapper, bool).apply { isAccessible = true }
    private val loadStatus = loader.loadClass("$APP.base.viewmodel.a")
    private val loadFailures = listOf("a", "b", "c").map { "${loadStatus.name}\$$it" }.toSet()
    private val glide = loader.loadClass(version.previewLoader)
    private val glideModel = glide.getDeclaredMethod("p", Context::class.java, Any::class.java,
        int, int, int, Float::class.javaPrimitiveType)
    private val detailUtil = loader.loadClass("$DETAIL.utils.PickerDetailUtil")
    private val item = loader.loadClass(WIDGET_ITEM)
    private val provider = item.getField("providerInfo")
    private val user = item.getField("user")
    private val lightPreview = item.getField("lightPreviewUrl")
    private val darkPreview = item.getField("darkPreviewUrl")
    private val requests = WeakHashMap<Any, Request>()
    private val previews = Collections.synchronizedMap(WeakHashMap<String, Preview>())

    private class Request(val packageName: String, val includeCatalog: Boolean, val local: Any)
    private class Preview(val candidate: AssistantWidgetCandidate, var bitmap: Bitmap? = null)

    fun open(fragment: Any, packageName: String, includeCatalog: Boolean): Boolean {
        val target = navigator.invoke(fragment) ?: return false
        navigate.invoke(target, fragment, Bundle().apply {
            putString("appPackage", packageName)
            putBoolean(LOCAL_WIDGETS, true)
            putBoolean(INCLUDE_CATALOG, includeCatalog)
        })
        return true
    }

    fun install(module: XposedModule, collect: (Activity, String) -> List<AssistantWidgetCandidate>) {
        module.hook(detail.getDeclaredMethod("loadDataFromIntent", Bundle::class.java))
            .setId("native_widget_detail_arguments").intercept { chain ->
                val result = chain.proceed()
                runCatching {
                    val fragment = checkNotNull(chain.thisObject)
                    val viewModel = getModel.invoke(fragment) ?: return@runCatching
                    requests.remove(viewModel)
                    val args = chain.args[0] as? Bundle ?: return@runCatching
                    val marked = args.getBoolean(LOCAL_WIDGETS)
                    val appPage = args.getString("type") == "3" && args.getString("implUniqueCode").isNullOrEmpty()
                    if (!marked && !appPage) return@runCatching
                    val pkg = args.getString("appPackage")?.takeIf { '.' in it } ?: return@runCatching
                    val activity = getPickerActivity.invoke(fragment) as? Activity ?: return@runCatching
                    val candidates = collect(activity, pkg)
                    if (candidates.isEmpty()) return@runCatching
                    requests[viewModel] = Request(pkg, !marked || args.getBoolean(INCLUDE_CATALOG), localData(activity, pkg, candidates))
                    HookLog.i("Native widget detail: $pkg, source=${getOpenSource.invoke(fragment)}, local=${candidates.size}")
                }.onFailure { HookLog.w("Unable to prepare Android widget detail", it) }
                result
            }

        module.hook(model.getMethod("getPickerDetailList", Bundle::class.java))
            .setId("native_widget_detail_load").intercept { chain ->
                val request = requests[chain.thisObject]
                if (request == null || request.includeCatalog) chain.proceed()
                else success.invoke(chain.thisObject, request.local, false)
            }

        module.hook(success).setId("native_widget_detail_merge").intercept { chain ->
            val request = requests[chain.thisObject]
            val official = chain.args[0]
            val data = if (request == null || official == null || official === request.local) null else runCatching {
                val returnedRows = (getRows.invoke(official) as List<*>).filterNotNull()
                val originalRows = returnedRows.filterNot { row ->
                    getWidget.invoke(row) != null && getRowAppName.invoke(row) == request.packageName &&
                        getRowPackage.invoke(row) != request.packageName
                }
                val providers = originalRows.mapNotNull { row ->
                    getWidget.invoke(row)?.let { getProvider.invoke(it) }
                }.toSet()
                val extra = (getRows.invoke(request.local) as List<*>).filter { row ->
                    getProvider.invoke(getWidget.invoke(row)) !in providers
                }
                if (originalRows.isEmpty()) request.local
                else if (extra.isEmpty() && originalRows.size == returnedRows.size) official else
                    copyWrapper.invoke(null, official, originalRows + extra, null, null, null, 0,
                        null, null, null, null, null, null, null, false, 0, null, false, null, false, false, -2, null)
            }.onFailure { HookLog.w("Unable to merge Android widgets with the HyperOS catalog", it) }.getOrNull()
            if (data == null) chain.proceed() else chain.proceed(arrayOf(data, chain.args[1]))
        }

        module.hook(detail.getDeclaredMethod("dataLoadingStatus", loadStatus))
            .setId("native_widget_detail_local_fallback").intercept { chain ->
                val state = chain.args[0]
                val fallback = if (state?.javaClass?.name in loadFailures) runCatching {
                    val viewModel = checkNotNull(getModel.invoke(chain.thisObject))
                    val request = requests[viewModel] ?: return@runCatching false
                    success.invoke(viewModel, request.local, false)
                    true
                }.onFailure { HookLog.w("Unable to show installed Android widgets", it) }.getOrDefault(false) else false
                if (fallback) null else chain.proceed()
            }

        module.hook(glide.getDeclaredMethod("q", Context::class.java, string, int, Float::class.javaPrimitiveType))
            .setId("native_widget_detail_preview").intercept { chain ->
                val preview = previews[chain.args[1] as? String]
                val request = if (preview == null) null else runCatching {
                    val context = chain.args[0] as Context
                    val bitmap = preview.bitmap ?: AssistantWidgetPreviews.load(context, preview.candidate).also { preview.bitmap = it }
                    glideModel.invoke(null, context, bitmap, chain.args[2], 0, 0, chain.args[3])
                }.onFailure { HookLog.w("Unable to render Android widget preview", it) }.getOrNull()
                request ?: chain.proceed()
            }

        module.hook(detailUtil.getMethod("getAddTargetItemInfo", response))
            .setId("native_widget_detail_item").intercept { chain ->
                val result = chain.proceed()
                runCatching {
                    if (!item.isInstance(result)) return@runCatching
                    val data = getWidget.invoke(chain.args[0]) ?: return@runCatching
                    val preview = previews[getPreviewUrl.invoke(data) as? String] ?: return@runCatching
                    provider.set(result, preview.candidate.info)
                    user.set(result, preview.candidate.info.profile)
                    lightPreview.set(result, "")
                    darkPreview.set(result, "")
                }.onFailure { HookLog.w("Unable to set Android widget provider", it) }
                result
            }
    }

    private fun localData(activity: Activity, pkg: String, candidates: List<AssistantWidgetCandidate>): Any {
        val pm = activity.packageManager
        val packageInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
        val version = packageInfo?.versionName.orEmpty()
        val versionCode = packageInfo?.longVersionCode?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0
        val icon = runCatching { pm.getApplicationIcon(pkg) }.getOrElse { pm.defaultActivityIcon }
        val iconUrl = "android.resource://$pkg/${packageInfo?.applicationInfo?.icon ?: 0}"
        val appName = candidates.first().appLabel
        val density = activity.resources.displayMetrics.density
        val rows = candidates.sortedWith(compareBy({ it.columns * it.rows }, { it.columns }, { it.label }))
            .mapIndexed { index, candidate ->
                val info = candidate.info
                val marker = "miuixwidget-preview:${UUID.randomUUID()}"
                val desc = runCatching { info.loadDescription(activity)?.toString() }.getOrNull().orEmpty()
                val widgetInfo = newWidget.newInstance(info.provider.className, candidate.label,
                    desc.ifBlank { "${candidate.columns} × ${candidate.rows}" }, marker, marker, index,
                    (candidate.widthPx / density).toInt(), (candidate.heightPx / density).toInt(), null, 1, false, null)
                val row = newResponse.newInstance(info.provider.flattenToString(), "", 1, candidate.style,
                    candidate.style, pkg, iconUrl, appName, version, versionCode, "", version,
                    "", "", "", null, null, widgetInfo, null, null, null)
                setPay.invoke(row, false)
                previews[marker] = Preview(candidate)
                row
            }
        return newWrapper.newInstance(rows, pkg, iconUrl, appName, versionCode, version).also {
            setLocalAppIcon.invoke(it, icon)
        }
    }

    private companion object {
        const val DETAIL = "$APP.picker.business.detail"
        const val LOCAL_WIDGETS = "com.louxuanchen.miuixwidget.local_widgets"
        const val INCLUDE_CATALOG = "com.louxuanchen.miuixwidget.include_catalog"
    }
}
