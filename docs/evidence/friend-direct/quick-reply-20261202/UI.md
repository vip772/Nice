# 好友直达快捷回复窗口：UI 实施记录

本记录仅覆盖新 `FriendDirectReplyDialog` 和本功能说明的改动。Runtime 的发送、媒体选择、代际校验与资源结算由主代理整合，不能从本 UI 的类型检查推导整体功能已通过。

## 窗口与交互

- 复用 `ConversationAnalysisReportDialog` 的原生 Nice `pageColor/cardColor/panelColor/foreground/accent/stroke/rounded/prepareWindow`，保留 Monet 语义配色；不在 runtime 引入 Compose。
- 标题“快捷回复”，收件人直接使用 Runtime 传入的 `Entry.name`，不在 UI 查询备注或联系人。
- 编辑区最多 4096 个 UTF-16 单位，支持多行文字及输入法的 Unicode 表情。
- 提供“表情”“图片”“视频”“发送”“取消”，没有语音或文件入口。
- 图片／视频按钮只通知 Runtime 选择附件。Runtime 返回附件标签后，窗口显示可移除的选择项；选择本身不发送，用户仍须点击“发送”。窗口不接收 URI、路径、位图，不读盘、不解码、不新建线程或 Handler。
- 空白文字且没有附件时禁止发送；有附件时允许空文字。发送中禁用编辑、附件和发送按钮，取消仍能交给 Runtime 清理。
- `failure` 只更新状态并恢复可编辑状态，不改写输入草稿或附件标签。成功由 Runtime 调用回复窗的 `close()`；UI 不持有好友名单窗口，因此不会顺带关闭名单。
- `close`／系统返回的 `dismissed` 回调至多通知一次；`cleanupComplete` 只有窗口实际关闭后才成立。`show()` 重用当前草稿，供附件 picker 返回后恢复，不重建草稿。

## 表情范围

当前代码库未发现可直接复用的微信文字表情选择器。`gameemoji` 是骰子／猜拳发送选择，不能用作聊天表情面板。本窗口采用 12 项常用微信文字表情按钮，将下列文本插入光标／当前选区：

`[微笑]`、`[呲牙]`、`[偷笑]`、`[憨笑]`、`[调皮]`、`[流泪]`、`[捂脸]`、`[拥抱]`、`[强]`、`[握手]`、`[抱拳]`、`[爱心]`。

这是一组文字插入按钮，不是微信原生完整表情面板，不提供收藏表情、表情商店、动图或图片表情资源。输入法表情入口继续可用。上述文字在真实微信中的图形化呈现、输入法行为和触摸布局均待实机验收。

## 与 Runtime 约定的 API

```kotlin
FriendDirectReplyDialog(
    activity: Activity,
    recipientName: String,
    submitted: (String) -> Unit,
    pickImage: () -> Unit,
    pickVideo: () -> Unit,
    dismissed: () -> Unit,
    clearAttachment: () -> Unit = {},
)
```

所有方法在主线程调用：

| 方法 | 作用 |
| --- | --- |
| `show()` | 显示或恢复同一个尚未关闭的回复窗口 |
| `busy(Boolean)` | 更新发送中状态；不会清除草稿 |
| `picking(Boolean)` | 更新选择中状态；进入选择时隐藏键盘和文字表情区，不 dismiss |
| `attachment(String?)` | 仅更新短显示标签；null 表示没有附件 |
| `failure(String?)` | 展示经过 Runtime 归一化的用户提示，不接收任意异常或文件路径 |
| `close()` | 关闭回复窗；触发一次 dismissed 通知 |
| `cleanupComplete()` | 返回已结束且原生窗口不再 showing 的状态 |

`submitted` 仅回传当前文字；真实附件始终由 Runtime 的当前有效 session 持有。Runtime 在 picker 返回后先更新附件及 `picking(false)`，再 `show()`；移除附件回调应同步清理自己的附件并调用 `attachment(null)`，避免显示与实际发送状态不一致。

## 验证状态

新 `FriendDirectReplyDialog.kt` 已通过 Android SDK37 定向 Kotlin 编译，job `bash-dc49513afcfe4791` 返回 0。编译使用 Kotlin 2.4.0、真实 Android SDK37，以及前一轮 final3 的生产 SDK 依赖和 friend-paths；此次只重编该新 UI 文件，未用 Nice 生产替身，也不是完整当前工作树 SDK 编译。结果见[编译结果](</tmp/nice-friend-reply-dialog-sdk-20261202-l9x8pgv7/result.json>)，日志见[编译日志](</tmp/nice-friend-reply-dialog-sdk-20261202-l9x8pgv7/compile.log>)；仅有 Android `SHOW_IMPLICIT` 弃用警告。

限定范围的三文件检查已通过：无尾空格，6 个文档链接目标存在，约定 API 均在源码中，源码不含直接发送、磁盘访问或线程／Handler 创建；`git diff --check -- docs/FRIEND_DIRECT.md` 返回 0。这是源码与文档核验，不是 Android 交互行为执行。

完整当前工作树 SDK/API102、真实 Runtime 发送／picker／清理回归及资源结算由主代理统一记录；本记录不预填其通过状态。新窗口真实绘制、横竖屏／大字体、键盘遮挡、选择后返回、发送后的收件人及消息内容均待实机验收。本子任务没有执行 Gradle／APK、手机操作、CI、暂存、提交或推送。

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

Picker 只读复核曾发现：`onActivityResumed` 若先于已投递但尚未在主线程处理的 SELECTED 消息运行，并立即 `picker.close()`，后到的 receive 会关闭合法 FD。已向主代理报告恢复时保留 receiver、在明确取消／替换时失效旧 operation 后取消旧请求的方向；同 host 同 room carrier 恢复前保留 Returning。父 Runtime 的最终实现与 SELECTED／resume／迟到 FD 回归由主代理记录。

已交给 Native 的图片／视频源继续保留，不以 UI 关闭、选择返回、原生 void 返回或进程重启作为删除依据；64 文件／256 MiB inbox 是明确的磁盘容量限制，和内存准入权重分开记录。当前读取的方法链未提供可靠的源文件释放回调，不能由本地视频记录出现推导所有媒体源均可删除。

以上仅为指定方法链与当前代码的静态读取，不是宿主运行、网络送达或端到端验收。Native 原文为用户提供的 3180 解包，历史记录已注明仅交叉核对选定签名，未证明整个解包与安装 APK 字节完全相同，见[原始来源边界](</root/Nice/docs/evidence/auto-redpacket/RESUME_RESOURCE_STATUS.md#L101>)。
