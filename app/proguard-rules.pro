-keep class com.nice.mm.runtime.NiceEntry { *; }
-keep class com.nice.mm.VoicePanelActivity { *; }
-keep class com.nice.mm.GameEmojiActivity { *; }
-keep class com.nice.mm.QuoteXiaoweiActivity { *; }
-adaptresourcefilecontents META-INF/xposed/java_init.list

-keep class com.nice.mm.runtime.config.ConfigConnectionReceiver { *; }

# Error reporting identifies only module frames; retain names through release obfuscation.
-keepnames class com.nice.mm.runtime.** { *; }
-keepattributes SourceFile,LineNumberTable
-keep class me.yun.silk.SilkCodec { *; }

# BeanShell resolves script API and interpreter internals by name.
-keep class bsh.** { *; }
-keep class com.nice.mm.runtime.plugin.** { *; }
# pl script DTO import/field/getter ABI; retain just this public data type.
-keep class me.hd.wauxv.data.bean.info.GroupInfo { public *; }
-keep class me.hd.wauxv.data.bean.info.FriendInfo { public *; }
-keep class t.mma.hooks.api.model.WeChatContact { public *; }
-keep class t.mma.hooks.api.model.ContactLabelBean { public *; }
# PL message menu BeanShell imports, fields and detached media return types.
-keep class me.hd.wauxv.data.bean.MsgInfoBean { public *; }
-keep class me.hd.wauxv.data.bean.MsgInfoBean$ImageMsg { public *; }
-keep class t.mma.hooks.items.script.ScriptMessageBean { public *; }
-keep class t.mma.hooks.items.script.ScriptQuoteMsgBean { public *; }
-keep class t.mma.hooks.api.model.WeChatMessage { public *; }
-keep class t.mma.hooks.api.model.WeChatMessageTypes { public *; }
-keep class t.mma.hooks.api.model.WeChatQuoteMsg { public *; }
-keep class t.mma.hooks.api.model.WeChatImageMsg { public *; }
-keep class t.mma.hooks.api.model.WeChatVideoMsg { public *; }
-keep class t.mma.hooks.api.model.WeChatFileMsg { public *; }
-keep class t.mma.hooks.api.model.WeChatTransferMsg { public *; }
-keep class t.mma.hooks.api.model.WeChatPatMsg { public *; }
-keep class me.hd.wauxv.plugin.api.callback.PluginCallBack
-keep interface me.hd.wauxv.plugin.api.callback.PluginCallBack$HttpCallback { public *; }
-keep interface me.hd.wauxv.plugin.api.callback.PluginCallBack$DownloadCallback { public *; }

# Public PluginApi/PluginData/PluginUi and nested classes are included in plugin.** above.
-keep class com.nice.mm.runtime.host.HostDirectory$ContactPage { public *; }

# Runtime reaches only this app-owned host-renderer factory through its Android-only port.
-keep class com.nice.mm.host.homebar.ComposeHomeBar {
    public static com.nice.mm.runtime.host.homebar.HomeBarUi create(android.app.Activity, android.view.View, java.util.List, com.nice.mm.runtime.host.homebar.HomeBarUi$Configuration, com.nice.mm.runtime.host.homebar.HomeBarUi$State, com.nice.mm.runtime.host.homebar.HomeBarUi$Callbacks);
}
