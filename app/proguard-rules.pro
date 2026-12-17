# Keep libxposed entry and hook classes reachable for LSPosed.
-keep class com.louxuanchen.miuixwidget.XposedEntry { *; }
-keep class com.louxuanchen.miuixwidget.hook.** { *; }
