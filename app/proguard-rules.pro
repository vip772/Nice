-keep class com.nice.mm.runtime.NiceEntry { *; }
-keep class com.nice.mm.GameEmojiActivity { *; }
-adaptresourcefilecontents META-INF/xposed/java_init.list

-keep class com.nice.mm.runtime.config.ConfigConnectionReceiver { *; }

# Error reporting identifies only module frames; retain names through release obfuscation.
-keepnames class com.nice.mm.runtime.** { *; }
-keepattributes SourceFile,LineNumberTable
-keep class me.yun.silk.SilkCodec { *; }

# BeanShell resolves script API and interpreter internals by name.
-keep class bsh.** { *; }
-keep class com.nice.mm.runtime.plugin.** { *; }

# Public script API is reached by BeanShell reflection.
-keep class com.nice.mm.runtime.plugin.PluginApi { public *; }
-keep class com.nice.mm.runtime.plugin.PluginApi$* { public *; }
-keep class com.nice.mm.runtime.plugin.PluginData { public *; }
-keep class com.nice.mm.runtime.plugin.PluginFiles { public *; }
-keep class com.nice.mm.runtime.plugin.PluginHttp { public *; }
-keep class com.nice.mm.runtime.plugin.PluginUi { public *; }
-keep class com.nice.mm.runtime.plugin.PluginUi$* { public *; }
-keep class com.nice.mm.runtime.plugin.PluginMessages { public *; }
-keep class com.nice.mm.runtime.plugin.PluginCode { public *; }
-keep class com.nice.mm.runtime.host.HostDirectory$ContactPage { public *; }

# Runtime reaches only this app-owned host-renderer factory through its Android-only port.
-keep class com.nice.mm.host.homebar.ComposeHomeBar {
    public static com.nice.mm.runtime.host.homebar.HomeBarUi create(android.app.Activity, android.view.View, java.util.List, com.nice.mm.runtime.host.homebar.HomeBarUi$Configuration, com.nice.mm.runtime.host.homebar.HomeBarUi$State, com.nice.mm.runtime.host.homebar.HomeBarUi$Callbacks);
}
