# 聊天工具移植审查

## 基线与范围

Nice dev起点 `410a3283190715099ad97319c6569afa2bf4a6b0`，pl只读dev `678d1bf887926c077eceacdd17f0989f3bd402dc`。两仓库开始时干净，远端同哈希。用户要求纯移植／Nice主题／生命周期管控，快捷已读明确排除加号注入；完成后直接中文提交推送。

新增两个功能ID：`quick_read`、`remove_restrictions`。后者三个开关聚合，一个目录计数；四个字段全部统一备份，旧备份默认关闭。页面与搜索／已开启路由一致，二三级Material3沿用项目开关组件。没有引入其它功能、铃声控制、自定义悬浮底栏或旧菜单入口。

版本1.0.81（90）。用户在本次开始前明确确认群聊分析1.0.80（89）/410a328实机成功；原交付文档的“待验收”是当时状态，不改写历史记录，不补记量化性能或构建。

## 原生合同

微信8.0.78/3180主进程，使用实际Application类加载器。对 `/tmp/wechat8078.apk` 校验SHA256为 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。已扫描17个DEX精确确认24个Hook／直接调用合同，脚本 `scripts/check_chat_native_contracts.py`。

- 输入上报：`com.tencent.mm.ui.chatting.component.cn.u0(int):void`，前置短路。
- 通话媒体：`pq.b.C(Context)`、`D(Context,OnClickListener)`、`e(Context)`、`f(Context,OnClickListener)`、`h(Context,boolean,OnClickListener)`、`i(Context,boolean,Bundle)`、`v(Context)`、`w(Context,OnClickListener)`、`H()`，均static boolean，返回false。对应原版锚点 `MicroMsg.DeviceOccupy` 与四类检查，H来自多聊检查的调用链。
- 语音作用域：静态 `com.tencent.mm.ui.chatting.viewitems.nq.g(gk5.d,storage.e9,MsgQuoteItem):boolean`；finally退出ThreadLocal深度。`IEvent.e():boolean`成功后仅VoipCheckIsDeviceUsingEvent且深度>0时把`g:fm.g10`的`a/b/c:boolean`置false，字符串d保持。事件声明继承IEvent，方法不伪造在子类。
- 转发：`SelectConversationUI.s8(boolean):boolean`前置返回false；`MvvmContactListUI.onCreate(Bundle):void`及`sr5.d5.F7():of5.a`前置严格来源／原始上限检查。`ao5.o.getIntent():Intent`仅直接调用。原版候选MvvmSelectContactUI在该宿主没有声明，实际安装为上述三目标。
- 快捷已读：LauncherUI实际继承`MMFragmentActivity.dispatchTouchEvent(MotionEvent):boolean`。只在receiver真实LauncherUI且自有拖动命中时消费，DOWN原生保留，无关手势、页面原样执行。不额外Hook父级Activity重复处理；不涉及ViewGroup.dispatchTouchEvent共享目标。
- 原生会话服务：`gp0.j1.v(Class):lp0.a` / `tn3.c4` → `h2.ej():storage.l4` → `l4.b0(String):boolean`直接调用，无捕获存储观察Hook；消息服务复用MessageStorage，`f9.Za`分表、`O3(String,long)`按服务器ID取回并核对本地ID和原内容、`Ic(long,e9)`原生更新；失败使用原内容比较条件的SQL回退。

## 生命周期与间接关系

快捷已读：1物理修改目标、5通用句柄上限、4转交句柄（目录租约／回执适配／手势owner／Activity生命周期）、1后台任务、1目录租约、无常驻缓存。全局结果回调2／本功能1、跨代清理回调1；清理失败保留句柄与额度以供下次关闭／开启重试。手势数据只在本代所有者中，暂停、销毁和关闭恢复原alpha／移除ghost；迟到结果检查代际和弱手势身份。数据库批次固定wrapper身份，变更或关闭停止。没有私人运行时线程池。

移除拦截：单开输入1、通话11（10修改+1成功观察）、转发3；同开15物理目标（14修改+1成功观察），通用15、资源槽20，无后台任务／业务缓存／自有外部句柄。选中路径才装，缺方法或安装失败由FeatureContext整组回滚，关闭不保留ThreadLocal值（调用finally归还）。

同目标检索：输入／通话／转发三组无既有业务同目标所有者；QuickRead的Activity触摸目标与消息详情／分组／沉浸的ViewGroup触摸目标不同，不扩大共享白名单。N转发／插件可能打开原生转发页，来源过滤限制为原生默认9上限；不更改N转发自身选择器。侧屏已有清空未读是另一主动入口，新功能不调用侧屏owner、不依赖其开关，字段语义一致；同时写入通过原生已读和原内容条件保持幂等，不修改其它资源／配置。可信脚本自行占用相同目标仍按现有独占拒绝，不强行覆盖。

## 本地验证

最终七项检查全部退出0，检查前后1086个源码／配置／验证输入SHA256一致。命令与退出码见[validation.json](validation.json)，完整输入见[inputs-after.json](inputs-after.json)，各命令日志保留于本目录。允许的定向检查：

1. `python3 scripts/check_project.py`：四开关16状态、两功能计数、完整本地／备份恢复、旧schema迁移、搜索与无加号配置；原项目核心及生命周期。
2. `python3 scripts/check_payment_page_sdk.py`：全部真实runtime/core/app SDK/API102与Compose设置页面定向编译。
3. `NICE_CHAT_WORK=/tmp/nice-chat-check python3 scripts/check_chat_utilities.py`：真实安装器／FeatureRegistry／RuntimeServices，三拦截8开关组合；20转发来源／上限组合；语音事件作用域外保留／内仅三布尔清除／异常finally；两新功能双向启停及80重开；15处安装失败回滚；原版角标阈值、取消／关闭恢复；已读真实算法／原生调用次数、红包／群收款掩码与语音fallback比较写入；与真实N转发两顺序启停共存。Android／微信方法体均为显式JVM夹具，不是ART验收。
4. `python3 scripts/check_chat_native_contracts.py`：实际17DEX 24精确声明／返回与参数合同。
5. `python3 scripts/check_forward.py`：N转发及共享菜单直接消费者回归，包含此前群聊分析安装器。
6. `python3 scripts/check_choice_ui.py` 和 `git diff --check`。

失败保留：首次核心守卫指出业务目录包含Handler实现，已按既有层次调整至Host适配器，业务入口仅委托；首次回归缺Android OnClickListener声明、Intent.removeExtra夹具未删除Bundle字段均修正测试契约后通过，不放宽生产条件；代理服务中断不算验证成功。

## 平台边界

未运行Gradle、不构建APK、不操作手机、不跟踪CI。两新功能的真实拖动手感、红点／数字角标、最近语音分表、微信通知、正在输入网络上报、通话媒体、实际超9目标发送、ART卸载及长期性能均待实机验收。本地结果不承诺零掉帧或全脚本兼容。用户对群聊分析的成功确认只属于上版该功能。
