package com.louxuanchen.miuixwidget.hook

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import com.louxuanchen.miuixwidget.hook.PersonalAssistantHooks.APP
import io.github.libxposed.api.XposedModule

internal object AssistantWidgetHomeEntry {
    fun install(module: XposedModule, loader: ClassLoader, launchPicker: (Context) -> Boolean) {
        val content = loader.loadClass("$APP.core.view.AssistContentView")
        val enter = content.getDeclaredMethod("onEnter", Boolean::class.javaPrimitiveType)
        val scrollView = content.getMethod("getScrollView")
        val headContainer = content.getMethod("getHeadContainer")
        val liteMode = loader.loadClass("$APP.utils.s").getDeclaredField("i").apply { isAccessible = true }
        val buttonConstructor = loader.loadClass("miuix.appcompat.widget.Button").getConstructor(Context::class.java)
        val entryId = View.generateViewId()

        module.hook(enter).setId("assistant_widget_home_entry").intercept { chain ->
            val result = chain.proceed()
            try {
                val scroller = scrollView.invoke(chain.thisObject) as? View
                val containerId = scroller?.resources?.getIdentifier("cell_container", "id", APP) ?: 0
                val container = if (containerId != 0) scroller?.findViewById<LinearLayout>(containerId) else null
                if (container != null && container.orientation == LinearLayout.VERTICAL) {
                    val context = container.context
                    val head = headContainer.invoke(chain.thisObject) as? View
                    val stockId = container.resources.getIdentifier("picker_entry_container", "id", APP)
                    val stock = if (stockId != 0) head?.findViewById<View>(stockId) else null
                    val needsEntry = liteMode.getBoolean(null) || stock?.isShown != true ||
                        !stock.isClickable || !stock.isEnabled || stock.alpha == 0f
                    val existing = container.findViewById<View>(entryId)
                    if (existing != null || !needsEntry) {
                        existing?.visibility = if (needsEntry) View.VISIBLE else View.GONE
                        return@intercept result
                    }
                    val button = (buttonConstructor.newInstance(context) as Button).apply {
                        id = entryId
                        text = "添加小组件"
                        setAllCaps(false)
                        setOnClickListener { view ->
                            val launched = runCatching { launchPicker(view.context) }
                                .onFailure { HookLog.w("Assistant home picker launch failed", it) }
                                .getOrDefault(false)
                            if (!launched) Toast.makeText(view.context, "无法打开小组件库", Toast.LENGTH_SHORT).show()
                        }
                    }
                    val spacing = (8f * container.resources.displayMetrics.density).toInt()
                    val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        topMargin = spacing
                        bottomMargin = spacing
                    }
                    container.addView(button, 0, params)
                    HookLog.i("Android widget entry added to Personal Assistant home")
                }
            } catch (e: Exception) {
                HookLog.w("Assistant widget home entry unavailable", e)
            }
            result
        }
    }
}
