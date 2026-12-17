package com.louxuanchen.miuixwidget.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import com.louxuanchen.miuixwidget.ConfigKeys

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ConfigRepository.init(this)
        setContent {
            val dark = isSystemInDarkTheme()
            MiuixTheme(colors = if (dark) darkColorScheme() else lightColorScheme()) {
                AppScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ConfigRepository.bump()
    }
}

@Composable
private fun AppScreen() {
    val context = LocalContext.current

    var assistant by remember { mutableStateOf(false) }
    val search = rememberTextFieldState()
    var apps by remember { mutableStateOf<List<WidgetApp>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshToken by remember { mutableStateOf(0) }

    val autoEnableAll = ConfigRepository.autoEnableAll(assistant)
    LaunchedEffect(refreshToken, autoEnableAll) {
        if (autoEnableAll) return@LaunchedEffect
        loading = true
        val loaded = withContext(Dispatchers.IO) { loadWidgetApps(context) }
        apps = loaded
        loading = false
    }

    val trimmedQuery = search.text.toString().trim()
    val filteredApps = apps.filter { app ->
        trimmedQuery.isEmpty() ||
            app.label.contains(trimmedQuery, ignoreCase = true) ||
            app.packageName.contains(trimmedQuery, ignoreCase = true)
    }

    val listState = rememberLazyListState()
    val backdrop = rememberLayerBackdrop()
    val layoutDirection = LocalLayoutDirection.current
    val dark = isSystemInDarkTheme()
    val colors = MiuixTheme.colorScheme
    val background = Brush.linearGradient(
        listOf(
            colors.primary.copy(alpha = if (dark) 0.16f else 0.13f).compositeOver(colors.background),
            colors.background,
            colors.secondaryContainer.copy(alpha = if (dark) 0.22f else 0.42f).compositeOver(colors.background),
        ),
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().layerBackdrop(backdrop).background(background))
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                GlassTopAppBar(
                    title = "小米小组件增强",
                    isContentScrolled = listState.canScrollBackward,
                    expandable = false,
                    backdrop = backdrop,
                    bottomContent = {
                        GlassSegmentedTabRow(
                            tabs = listOf("系统桌面", "负一屏"),
                            selectedIndex = if (assistant) 1 else 0,
                            onSelect = { assistant = it == 1 },
                            backdrop = backdrop,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    },
                )
            },
        ) { innerPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { SyncStatusCard(assistant, backdrop) }

                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            checked = autoEnableAll,
                            onCheckedChange = { ConfigRepository.setBool(ConfigKeys.autoEnableKey(assistant), it) },
                            title = "自动为所有应用开启",
                            summary = "包括新安装的应用。关闭后可逐个选择应用。",
                        )
                    }
                }

                if (assistant) {
                    item { AssistantSettings() }
                } else item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SwitchPreference(
                                checked = ConfigRepository.blurEnabled(),
                                onCheckedChange = { ConfigRepository.setBool(ConfigKeys.BLUR_ENABLED, it) },
                                title = "背景模糊",
                                summary = "让桌面识别模糊能力。小组件自身的不透明背景可能遮住效果",
                            )
                            SwitchPreference(
                                checked = ConfigRepository.autoScale(),
                                onCheckedChange = { ConfigRepository.setBool(ConfigKeys.AUTO_SCALE, it) },
                                title = "自动缩放",
                                summary = "启用桌面的小组件自动缩放判定",
                            )
                            SwitchPreference(
                                checked = ConfigRepository.miuiWidgetMode(),
                                onCheckedChange = { ConfigRepository.setBool(ConfigKeys.MIUI_WIDGET_MODE, it) },
                                title = "小米小组件识别（实验）",
                                summary = "尝试满足桌面的堆叠资格判定。尺寸和类型限制仍由桌面处理",
                            )
                        }
                    }
                }

                if (!autoEnableAll) {
                    item { SmallTitle(text = "选择要启用的应用") }

                    item {
                        GlassTextField(
                            state = search,
                            label = "搜索应用",
                            useLabelAsPlaceholder = true,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    item {
                        TextButton(
                            text = if (loading) "正在加载应用列表…" else "刷新应用列表",
                            onClick = { refreshToken++ },
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (!loading && filteredApps.isEmpty()) {
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "没有找到带小组件的应用",
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                                )
                            }
                        }
                    }

                    items(filteredApps, key = { it.packageName }) { app ->
                        AppItem(app, assistant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncStatusCard(assistant: Boolean, backdrop: Backdrop) {
    val dark = isSystemInDarkTheme()
    val synced = ConfigRepository.serviceBound && !ConfigRepository.hasPendingChanges
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth()
            .glassPanel(
                backdrop = backdrop,
                shape = GlassShape(24.dp),
                style = GlassDefaults.style(dark),
                material = GlassMaterials.puredThinGlass(dark),
                stroke = GlassEdgeStrokes.forTheme(dark),
                shadow = null,
                shading = false,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).background(if (synced) colors.primary else colors.onBackgroundVariant, CircleShape))
            Text(
                text = when {
                    !ConfigRepository.serviceBound -> "等待连接 LSPosed 服务"
                    ConfigRepository.hasPendingChanges -> "设置等待同步"
                    else -> "LSPosed 设置已同步"
                },
                style = MiuixTheme.textStyles.title3,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (assistant) {
                "在 LSPosed 中勾选「智能助理」。修改设置后，重新启动智能助理。"
            } else {
                "使用支持 HYOS 加载的 LSPosed，并勾选「系统桌面」和「系统框架」。修改设置后，重新启动桌面。"
            },
            style = MiuixTheme.textStyles.body2,
            color = colors.onBackgroundVariant,
        )
    }
}

@Composable
private fun AssistantSettings() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                checked = ConfigRepository.assistantStack(),
                onCheckedChange = { ConfigRepository.setBool(ConfigKeys.ASSISTANT_STACK, it) },
                title = "在堆叠中添加",
                summary = "在堆叠的「＋」列表中显示尺寸匹配的安卓小组件",
            )
            SwitchPreference(
                checked = ConfigRepository.assistantRadius(),
                onCheckedChange = { ConfigRepository.setBool(ConfigKeys.ASSISTANT_RADIUS, it) },
                title = "统一圆角",
                summary = "将安卓小组件裁剪为 26 dp 圆角",
            )
            SwitchPreference(
                checked = ConfigRepository.assistantBlur(),
                onCheckedChange = { ConfigRepository.setBool(ConfigKeys.ASSISTANT_BLUR, it) },
                title = "背景模糊",
                summary = "使用负一屏的背景材质，效果取决于设备和小组件背景",
            )
        }
    }
}

@Composable
private fun AppItem(app: WidgetApp, assistant: Boolean) {
    val effective = ConfigRepository.isAppEnabled(app.packageName, assistant)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                checked = effective,
                onCheckedChange = { enabled ->
                    ConfigRepository.setAppMode(
                        app.packageName,
                        if (enabled) ConfigKeys.MODE_ENABLE else ConfigKeys.MODE_DISABLE,
                        assistant,
                    )
                },
                title = app.label,
                summary = "${app.providerCount} 个小组件",
                startAction = {
                    val icon = app.icon
                    if (icon != null) {
                        Image(
                            bitmap = icon,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.secondaryContainer),
                        )
                    }
                },
            )
        }
    }
}
