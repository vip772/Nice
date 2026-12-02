# 好友直达快捷回复窗口：UI 实施记录

本记录仅覆盖当前 `FriendDirectReplyDialog` 的原生 UI 与它向 Runtime／原生表情适配器提供的接口。好友会话、附件处理、原生表情面板生命周期及整体 Runtime 验证由相关代理分别负责；不能从本 UI 单文件编译推导端到端功能通过。

## 当前窗口与交互

- 复用 `ConversationAnalysisReportDialog` 的原生 Nice `pageColor/cardColor/panelColor/foreground/accent/stroke/rounded/prepareWindow`，保留 Monet 语义配色；不在 runtime 引入 Compose。
- 标题为“快捷回复”，收件人使用 Runtime 传入的 `Entry.name`，UI 不查询联系人或备注。
- 多行输入最多 4096 个 UTF-16 单位；保留 Unicode 文本及输入法表情。
- 工具区当前仅有“表情”“相册”两个入口。“表情”调用 `openEmoji`，“相册”调用 `openAlbum`；UI 不直接选择图片或视频，具体原生媒体选择由外部 adapter／Runtime 管理。
- 原生表情 View 由父／adapter 通过 `emojiPanel(View?)` 注入或移除。UI 可将已有 View 从旧 `ViewGroup` 移到自己的槽位；传 `null` 时只摘除 View 并回缩，不负责关闭原生 Panel。父负责同步原生可见状态及 Panel 的关闭／清理生命周期。进入 busy、picking 或窗口关闭会移除嵌入 View。
- 图片／视频等实际附件和发送状态由 Runtime 持有。UI 只显示短附件标签、提供移除入口；选择本身不发送，仍须显式点击“发送”。UI 不接收 URI、路径、位图，不读盘、不解码、不创建线程或 Handler。
- 空白文字且没有附件时禁止发送；有附件时允许空文字。忙碌／选择状态更新按钮与状态文案，取消仍可交给 Runtime 清理。失败提示恢复可编辑状态，不改写草稿或附件。
- 成功由 Runtime 关闭回复窗；不关闭好友名单窗口。关闭／dismissed 通知至多一次；`cleanupComplete` 仅在窗口确实关闭后成立。`show()` 可恢复同一窗口和草稿。

## 自适应布局

- 回复窗高度为 `WRAP_CONTENT`，宽度沿用 Nice 样式的窗口比例与上限。标题、收件人、编辑框、工具行及表情槽位位于可滚动内容区；底部“取消”“发送”操作栏在滚动区外固定显示。
- 内容短时窗口随内容包裹；内容超出可用高度时仅内容区滚动。窗口使用 `SOFT_INPUT_ADJUST_RESIZE`；IME 避让通过系统调整后的父测量约束完成，不对整个回复窗设固定高度。
- 微信原生面板槽的常规目标高度为 260dp，原生 child 使用 `MATCH_PARENT × MATCH_PARENT`。槽高按 `min(260dp, 父有限高度约束, 可用窗口内容高度)` 限制；可用窗口内容高度为扣除系统栏／刘海后的高度再减去根容器上下留白和固定操作栏。槽位不扣除前序标题或编辑区高度，以免短横屏／大字体下前序内容把原生槽压成 0；由外层滚动区容纳完整标题至面板内容，滚动可到达完整槽位。只有整个内容 viewport 为 0 时槽位才为 0。移除／隐藏表情 View 后槽位 `GONE`，回复窗随剩余内容回缩。
- Android R 及以上以 `WindowMetrics` 和 system bars／display cutout insets 计算可用屏幕高度；较早版本使用可见显示区域。以上是测量实现说明，不是实机尺寸或像素验收。

## 与 Runtime／原生表情适配器约定的 API

```kotlin
FriendDirectReplyDialog(
    activity: Activity,
    recipientName: String,
    submitted: (String) -> Unit,
    openEmoji: () -> Unit,
    openAlbum: () -> Unit,
    dismissed: () -> Unit,
    clearAttachment: () -> Unit = {},
)
```

所有 UI 方法由主线程调用：

| 方法 | 作用 |
| --- | --- |
| `show()` | 显示或恢复同一个尚未关闭的回复窗口 |
| `busy(Boolean)` | 更新发送状态；进入 busy 时移除表情 View，不清除草稿 |
| `picking(Boolean)` | 更新选择状态；进入选择时隐藏键盘并移除表情 View，不 dismiss |
| `attachment(String?)` | 只更新短显示标签；null 表示没有附件 |
| `failure(String?)` | 展示 Runtime 归一化的用户提示，不接收任意异常或路径 |
| `emojiPanel(View?)` | 注入／移除父提供的原生 View；传 null 只移除 View，不关闭 Panel |
| `insertTextAtSelection(String): Boolean` | 在选区插入原生回调提供的 Unicode 文本；选区边界不会切断代理对，插入后总长度不得超过 4096 UTF-16 单位；无有效选区时插入末尾 |
| `deleteSelection(): Boolean` | 有选区时删除整个选区；光标折叠时删除前一个完整 Unicode 码点／代理对；没有可删除内容时返回 false |
| `close()` | 关闭回复窗并最多一次触发 dismissed 通知 |
| `cleanupComplete()` | 返回已结束且窗口不再 showing 的状态 |

`submitted` 仅回传当前文字；附件实物及其生命周期仍由 Runtime 持有。`openEmoji`／`openAlbum` 仅是 UI 回调，不代表已打开面板或已完成选择。原生 Panel 的 `setVisible`、关闭与清理由父／adapter 执行；它可用 `emojiPanel(view)` 更新槽位，native text/delete 回调分别使用 `insertTextAtSelection`／`deleteSelection`。

## 上一版窗口（历史，仅描述已验收版本）

上一版已验收 UI 使用了 12 个常用微信文字表情按钮：`[微笑]`、`[呲牙]`、`[偷笑]`、`[憨笑]`、`[调皮]`、`[流泪]`、`[捂脸]`、`[拥抱]`、`[强]`、`[握手]`、`[抱拳]`、`[爱心]`；图片和视频分别有旧入口并走旧媒体 Activity。以上属于前一版历史，不是当前窗口实现。当前版本已移除这 12 个文字按钮、旧媒体 Activity 入口及其说明，以“表情”“相册”两个按钮和原生表情 View 注入接口替代。

## 验证状态

最新 `FriendDirectReplyDialog.kt` 已通过 Android SDK37 单文件 Kotlin 定向编译（K2JVMCompiler、JVM target 17，生产 SDK classes、SDK 依赖 jars、API102 jar 与真实 `android.jar`）；编译退出码 **0**。命令对唯一 UI Kotlin 源文件执行编译，未运行完整工作树 SDK、Runtime 集成测试、Gradle 或 APK。日志仅有 `SOFT_INPUT_ADJUST_RESIZE` 弃用警告，见[单文件编译日志](</tmp/nice-friend-direct-quick-reply-final-20261202/replydialog-short-slot-final-sdk37.log>)。

短窗槽位策略已改为不扣前序兄弟高度，短屏可由外层滚动到达正高原生槽。此处没有声称 D 的测试或整合审查已通过；若需短高测量断言，应在其 UI 专项回归中验证：前序内容较高但 viewport 仍大于 0 时槽位仍为正高且不超过 260dp／父／窗口约束，移除槽位后内容高度回缩。

真实设备像素、横竖屏／大字体、IME 避让、原生面板触摸和选表情后回填仍待实机验收。本子任务不运行 Gradle／APK，不操作手机，不追踪 CI，也不暂存、提交或推送。

## 3180 媒体边界审查（只读）

图片的精确入口为 `qs5.v5.ij(Context,String,String,int,String,String,b41.k7):void → jj → kj`，见[原生图片入口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/qs5/v5.smali#L1496>)。`kj` 将输入路径放入 `da0.g.a`，经 `ha0.w.rj` 启动持有该参数的异步协程，见[路径参数](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/da0/g.smali#L29>)及[异步入口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/ha0/w.smali#L379>)；[准备协程](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/qa0/f.smali#L80>) 在稍后读取源路径和长度，并等待 `oa0.e.K7` 后启动后续发送协程。`b41.k7` 的字段及 `toString()` 明确表示 ForwardInfo，见[数据类型](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/b41/k7.smali#L59>)，没有完成回调合同。因此 `ij` 的 void 返回与 `k7` 都不能证明源文件已读完或复制完。

[视频准备](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/qs5/d2.smali#L101>) 通过 `s61.c3.a(talker)` 得到并返回生成名称。`l=false` 分支在第 327–347 行复制源视频和缩略图，忽略 `com.tencent.mm.vfs.z6.d(String,String,boolean):long` 返回值；[VFS 复制函数](</storage/emulated/0/Download/wechat8078_decoded/smali_classes11/com/tencent/mm/vfs/z6.smali#L1937>) 可在失败时返回 `-1`，准备函数仍可返回非空名称。[原生完成入口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/qs5/d2.smali#L693>) 的精确签名是 `onPostExecute(Object):void`，内部强转 String，并在第 929 行调用 `s61.d3.p` 后忽略其 Boolean。准备返回名称与完成入口正常返回均不能单独作为成功判据。

`d3.p` 的精确描述符如下，见[本地视频记录入口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/d3.smali#L4663>)：

```text
(Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;
 Ljava/lang/String;ILjava/lang/String;ILpc5/qn6;
 Ljava/lang/String;Lcom/tencent/mm/plugin/msg/MsgIdTalker;
 Ljava/lang/String;Ljava/lang/String;ZJLpc5/p87;
 Ljava/lang/String;)Z
```

它委托 `d3.q`，最终返回 `s61.w2.x(v2,true):boolean`；[存储入口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/w2.smali#L5110>) 以插入返回 row id 是否不等于 `-1` 决定 Boolean。这只证明本地 VideoInfo 行接纳。[名称查询](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/d3.smali#L3722>) 是静态 `s61.d3.h(String):s61.v2`，委托存储按 filename 查询；字段语义如下。

| 符号 | 已核实语义及证据 |
| --- | --- |
| `v2.a:String` | fileName；[原生 toString](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/v2.smali#L1797>) 明确命名 |
| `v2.q:String`、`v2.i():String` | user/talker；[写入](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/d3.smali#L4724>) 使用 `d3.q` 的 recipient 参数，[getter](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/v2.smali#L1502>) 返回 q |
| `v2.n:long` | msgLocalId；[字段说明](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/v2.smali#L1901>)，由[本地消息插入](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/d3.smali#L5094>) 的返回值赋入 |
| `v2.g():String`、`v2.h():String` | 分别读取 v、w，见[getter](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/v2.smali#L1476>)；不能误作名称或收件人 |

主代理选定的最小方案是：让原生 prepare 只生成一次 name，随后在同一已计费 worker 上预检 `d3.h(name)==null`；保留唯一的原生 `onPostExecute` 调用及全部原生后处理，worker 等其完成后再次查询，只有记录非空、`a==name`、`i()==recipient` 且 `n>0` 才判“本地已提交”。不追加调用 `c3.a` 或 `d3.p`，不新增 Hook，也不将 void 正常返回当成功。最终实现、关闭／中断时的等待退出及本地回归由 B 与主代理核验，本记录只提供所选方案的原生合同。此检查仍不是送达证明；本次未取得 `c3.a` 的方法体，生成名的全局唯一性及不同原生发送者之间预检／插入的极端重名竞态没有被证明消除，不新增全局锁扩大范围。

prepare 本身没有对返回 name 调用 `d3.h` 或 `d3.p`。预检若命中已有记录，不得对该 name 执行回滚；[删除入口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/s61/d3.smali#L3065>) `d3.e(name):void` 会查找现有记录并处理其关联消息／视频条目。预检发生在 prepare 之后，也不反向证明同名 VFS 产物从未被触及。

上一轮独立媒体 Activity／ResultReceiver 的只读复核曾发现：`onActivityResumed` 若先于已投递但尚未在主线程处理的 SELECTED 消息运行，并立即 `picker.close()`，后到的 receive 会关闭合法 FD。该旧协议已在本轮移除；当前原生相册以本地路径回传，继续保留“host resume 先到不能取消合法迟到结果”的时序要求。当前两种返回顺序、原生列表订阅及旧请求隔离，以[本轮整合审查](../native-panels-20261202/REVIEW.md)为准。

已交给 Native 的图片／视频源继续保留，不以 UI 关闭、选择返回、原生 void 返回或进程重启作为删除依据；64 文件／256 MiB inbox 是明确的磁盘容量限制，和内存准入权重分开记录。当前读取的方法链未提供可靠的源文件释放回调，不能由本地视频记录出现推导所有媒体源均可删除。

以上仅为指定方法链与当前代码的静态读取，不是宿主运行、网络送达或端到端验收。Native 原文为用户提供的 3180 解包，历史记录已注明仅交叉核对选定签名，未证明整个解包与安装 APK 字节完全相同，见[原始来源边界](</root/Nice/docs/evidence/auto-redpacket/RESUME_RESOURCE_STATUS.md#L101>)。
