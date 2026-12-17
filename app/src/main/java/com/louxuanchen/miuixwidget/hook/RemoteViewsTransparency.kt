package com.louxuanchen.miuixwidget.hook

import android.content.Context
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Color
import android.util.TypedValue
import android.widget.RemoteViews
import java.util.concurrent.ConcurrentHashMap

internal object RemoteViewsTransparency {

    private const val MAX_TARGETS = 4
    private val idCache = ConcurrentHashMap<String, List<Int>>()

    fun transform(context: Context, views: RemoteViews, cfg: HookConfig): RemoteViews {
        val packageName = try {
            views.getPackage()
        } catch (_: Throwable) {
            null
        } ?: return views
        if (!cfg.isPackageEnabled(packageName)) return views
        val strip = cfg.stripBackground
        val radius = cfg.uniformRadius
        if (!strip && !radius) return views
        val layoutId = try {
            views.getLayoutId()
        } catch (_: Throwable) {
            0
        }
        if (layoutId == 0) return views
        val targets = findTargetIds(context, packageName, layoutId)
        if (targets.isEmpty()) return views
        return try {
            val copy = views.clone()
            for (id in targets) {
                if (strip) {
                    copy.setInt(id, "setBackgroundResource", 0)
                    copy.setInt(id, "setBackgroundColor", Color.TRANSPARENT)
                }
                if (radius) {
                    try {
                        copy.setViewOutlinePreferredRadius(id, cfg.radiusDp, TypedValue.COMPLEX_UNIT_DIP)
                    } catch (_: Throwable) {
                    }
                    try {
                        copy.setBoolean(id, "setClipToOutline", true)
                    } catch (_: Throwable) {
                    }
                }
            }
            copy
        } catch (t: Throwable) {
            HookLog.w("RemoteViews transform failed for $packageName", t)
            views
        }
    }

    private fun findTargetIds(context: Context, packageName: String, layoutId: Int): List<Int> {
        val key = "$packageName#$layoutId"
        idCache[key]?.let { return it }
        val parsed = try {
            parseLayoutIds(context, packageName, layoutId)
        } catch (t: Throwable) {
            HookLog.w("parse widget layout failed for $packageName/$layoutId", t)
            emptyList()
        }
        if (parsed.isNotEmpty()) {
            idCache[key] = parsed
        }
        return parsed
    }

    private fun parseLayoutIds(context: Context, packageName: String, layoutId: Int): List<Int> {
        val res: Resources = context.packageManager.getResourcesForApplication(packageName)
        val parser: XmlResourceParser = res.getLayout(layoutId)
        val result = LinkedHashSet<Int>()
        var depth = 0
        try {
            while (true) {
                val event = parser.next()
                if (event == XmlResourceParser.END_DOCUMENT) break
                if (event == XmlResourceParser.START_TAG) {
                    depth++
                    val tag = parser.name ?: ""
                    var id = 0
                    var hasBackground = false
                    var backgroundTransparent = false
                    for (index in 0 until parser.attributeCount) {
                        when (parser.getAttributeName(index)) {
                            "id" -> {
                                val resourceId = parser.getAttributeResourceValue(index, 0)
                                if (resourceId != 0) id = resourceId
                            }
                            "background" -> {
                                hasBackground = true
                                val resourceId = parser.getAttributeResourceValue(index, 0)
                                if (resourceId == android.R.color.transparent) {
                                    backgroundTransparent = true
                                }
                                val raw = parser.getAttributeValue(index)
                                if (raw != null && (
                                        raw.equals("#00000000", ignoreCase = true) ||
                                            raw.equals("@null", ignoreCase = true) ||
                                            raw.equals("@android:color/transparent", ignoreCase = true)
                                        )
                                ) {
                                    backgroundTransparent = true
                                }
                            }
                        }
                    }
                    val isRoot = depth == 1
                    val isContainer = isContainerTag(tag)
                    val isAndroidBackground = id == android.R.id.background
                    if (id != 0 && !backgroundTransparent &&
                        (isRoot || isAndroidBackground || (hasBackground && isContainer && depth <= 4))
                    ) {
                        if (result.size < MAX_TARGETS) result.add(id)
                    }
                } else if (event == XmlResourceParser.END_TAG) {
                    depth--
                }
            }
        } finally {
            try {
                parser.close()
            } catch (_: Throwable) {
            }
        }
        return result.toList()
    }

    private fun isContainerTag(tag: String): Boolean {
        return tag.endsWith("Layout") ||
            tag.endsWith("CardView") ||
            tag == "ScrollView" ||
            tag == "HorizontalScrollView" ||
            tag == "ViewPager" ||
            tag == "ViewStub"
    }
}
