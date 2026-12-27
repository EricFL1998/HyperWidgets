# HyperWidgets · 小米小组件增强

HyperOS 的 LSPosed 模块，为系统桌面和智能助理负一屏的安卓小组件提供原生选件入口、堆叠和外观增强。

## 兼容版本

| 组件 | 支持的版本 |
| --- | --- |
| 系统桌面 `com.miui.home` | `RELEASE-8.01.03.343-261102-12071722-R`、`RELEASE-8.01.03.1032-261123-12102056-R`、`RELEASE-8.01.03.1383-261207-12101349-R`、`RELEASE-8.01.03.1052-261123-12221900-R` |
| 智能助理 `com.miui.personalassistant` | `25.41.91.00-11202016`（`2541910`）、`25.41.95.00-12011158`（`2541950`）、`25.41.97.00-12161858`（`2541970`） |

桌面增强需要支持 HyperOS Runtime 原生模块加载的 LSPosed（API 102），以及 ARM64 版 HyperOS Rust 桌面。桌面 Hook 按安装版本的指令和符号绑定校验，未知桌面版本会跳过原生增强。桌面和负一屏的原生小组件选择页都由智能助理提供。

## 使用

在 LSPosed 中启用 HyperWidgets。桌面增强需要勾选「系统桌面」和「系统框架」。要使用原生选择页或负一屏功能，还需勾选「智能助理」。启用后重启设备。

在「添加小部件 → 全部应用」中选择带小组件的应用。堆叠「＋」提供符合当前堆叠尺寸的组件。模块默认也为新安装的应用自动开启。关闭「自动为所有应用开启」后，可逐个选择应用。

[GitHub 发布页](https://github.com/EricFL1998/HyperWidgets/releases) · [LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.ericfl1998.hyperwidgets)
