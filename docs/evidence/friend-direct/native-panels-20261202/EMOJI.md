# 好友直达：3180 原生表情面板与显式发送合同

适用宿主为微信 8.0.78（3180）主进程及宿主 Application ClassLoader；Nice 版本保持 1.0.136（145）。实现见 [FriendDirectNativeEmoji.kt](../../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectNativeEmoji.kt)。本页归档已核实的原生合同、适配器单文件编译和独立反射行为检查结果；完整 Runtime／UI 整合与资源结算见末尾主代理审查。

依据是 DexSQL 的类、方法及调用关系查询，以及用户提供的 3180 解包 Smali／XML 关键方法体。JADX 本轮不可用，未运行；这些核对未证明整个解包与设备安装 APK 字节完全相同。以下保留方法签名、来源定位和结论，不复制原生实现。

## 独立面板、主题与尺寸

原生实例为 `com.tencent.mm.view.SmileyPanelImpl`，继承链经过 `com.tencent.mm.api.SmileyPanel`、`ChatFooterPanel` 到 `LinearLayout`。构造签名是 public instance `(Context,boolean)`，委托 `(Context,AttributeSet,boolean)`；boolean 是 `darkMode`，不是功能开关。见[构造入口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L18>)及[双参数构造](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L438>)。构造按 boolean 选浅深样式，原生日志直接命名 `darkMode`；[样式](</storage/emulated/0/Download/wechat8078_decoded/res/values/styles.xml#L1828>)与[独立调用者](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/vg3/s.smali#L818>)相互印证。适配器根据 Activity 的 `uiMode` 传参，独立创建实例，不借用、移动或替换当前群的 `ChatFooter` 面板及监听。

布局资源是 [a77.xml](</storage/emulated/0/Download/wechat8078_decoded/res/layout/a77.xml>)：根高 `MATCH_PARENT`，内容 `NestedBounceView` 高 `0dp` 并使用 `weight=1`，内部面板也是 `MATCH_PARENT`。宿主必须提供明确正数高度的容器，原生子 View 使用 `MATCH_PARENT × MATCH_PARENT`；`WRAP_CONTENT` 不能满足该布局合同。240～280dp 可作为按可用窗口选择的产品尺寸，不能记作原生固定高度。

`setPortHeightPx(int):void` 是[空实现](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L1629>)。实际尺寸由布局与 [onSizeChanged(int,int,int,int)](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L1037>)处理：宽度参与列宽计算，高度低于 `4 × 52dp` 时使用 52dp 标签栏，否则 60dp；资源值见[尺寸定义](</storage/emulated/0/Download/wechat8078_decoded/res/values/dimens.xml#L1016>)。[PostCommentDialogUI 的独立使用](</storage/emulated/0/Download/wechat8078_decoded/smali_classes8/com/tencent/mm/plugin/game/luggage/ui/circle/PostCommentDialogUI.smali#L2827>)也以明确键盘高度添加面板。

## 回调只编辑当前好友草稿

| 原生合同 | 已核实语义与来源 |
| --- | --- |
| `setCallback(g7):void` | [setter](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L1267>)内部强转 `hg`；只实现空 marker `g7` 会失败。适配器的 Proxy 实现 `hg extends g7`。 |
| `hg.a(boolean,int):void` | 搜索框显隐通知；[接口定义](</storage/emulated/0/Download/wechat8078_decoded/smali_classes8/com/tencent/mm/pluginsdk/ui/chat/hg.smali>)。 |
| `hg.b(IEmojiInfo):void` | 收藏／贴纸／自定义表情选择，保留完整原生对象；[原生选择调用](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/vr/p.smali#L664>)。 |
| `hg.c():void` | 关闭请求；与上述选择同一独立回调接口。 |
| `setOnTextOperationListener(k0):void` | [setter](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L1585>)只写本实例 manager／子面板监听。 |
| `k0.a(String):void`、`k0.b():void` | 插入文字、删除；[接口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/pluginsdk/ui/k0.smali>)与 [ChatFooter 文字操作实现](</storage/emulated/0/Download/wechat8078_decoded/smali_classes3/com/tencent/mm/pluginsdk/ui/chat/f3.smali#L26>)核对。 |
| `k0.c(boolean):void`、`k0.d():void` | 发送可用状态、发送点击；[ChatFooter 的 d()](</storage/emulated/0/Download/wechat8078_decoded/smali_classes3/com/tencent/mm/pluginsdk/ui/chat/f3.smali#L197>)会点击原群发送按钮，适配器不转发。 |

`setTalkerName(String):void` 写入本实例 manager／列表状态，见[方法体](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L2122>)；适配器始终传入固定好友 ID。`p(boolean,boolean):void` 委托本实例 `manager.h` 控制自定义表情，见[入口](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L1247>)及[manager 实现](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/manager/d.smali#L1901>)。适配器传 `true,true`，保留原生文字表情、收藏／自定义贴纸、商店和搜索，设置 `setShowSend(false)`，只回传 `text/delete/selected/closed`。面板选择本身不发送。

面板初始为 `GONE`，事件须同时满足主线程、面板可见和当前回复守卫。隐藏时先将适配器 `visible=false` 再调用原生隐藏，拒绝同步及迟到回调；隐藏不因回复已失效而跳过。Runtime 的隐藏顺序为：自身 `emojiVisible=false` → `Panel.setVisible(false)` → 移除 UI 容器；发送中由 Runtime 隐藏面板、禁止替换草稿，失败保留草稿与选择。首次显示只检查当前回复资格，显示完成后才置可见，避免循环依赖。

## 完整原生对象与发送检查点

选择 token 固定适配器、收件人、原生 md5 及 `IEmojiInfo`，不会退化为图片路径或仅按 md5 重新查库。实际对象为 `EmojiInfo` 时直接使用；其他合法实现通过 public constructor `EmojiInfo(IEmojiInfo)` 转换，保留 CDN、AES、外部资源和发送策略等字段，见[复制构造](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/storage/emotion/EmojiInfo.smali#L427>)。

服务及发送合同如下：

| 调用 | 签名与作用 |
| --- | --- |
| `ph5.n0.c` | static `c(Class):ph5.m`，取得 emoji feature 服务。 |
| `com.tencent.mm.feature.emoji.b0.fj` | public instance `fj():b72.h`，取得原生发送 manager。 |
| `b72.h.Y` | public instance `Y(String,EmojiInfo,com.tencent.mm.storage.e9,p95.d,int):void`；[方法体](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/b72/h.smali#L4288>)。适配器显式传固定好友、完整对象、`null,null,0`。 |
| `b0.sj` | 普通好友分支 `sj(String,EmojiInfo,e9,MsgIdTalker,p95.d,int):void`；[实现](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/feature/emoji/b0.smali#L2222>)在 `e9=null` 时创建 type 47、`isSend=1`、指定 talker 的本地消息，然后进入原生上传任务。 |
| `com.tencent.mm.storage.f9.Za` | instance `Za(String):String` 返回收件人的真实分表，见[方法体](</storage/emulated/0/Download/wechat8078_decoded/smali_classes11/com/tencent/mm/storage/f9.smali#L11410>)；插入入口为同类的 [yb(e9):long](</storage/emulated/0/Download/wechat8078_decoded/smali_classes11/com/tencent/mm/storage/f9.smali#L19202>)。 |

原生 `void` 返回不作为提交成功。worker 通过现有 `MessageStorage` 和 `FriendDirectStore` 查询，调用前确认当前账号／数据库身份与回复守卫，记录真实分表及 `MAX(msgId)`，原生调用前再次核对守卫。调用后只核对该分表中新 ID、固定 talker、`(type & 65535)=47`、`isSend=1` 的记录；最多读取 9 条，超过 8 条拒绝，且必须恰好有一条 md5 匹配才返回 true。

md5 可匹配 `imgPath` 或消息正文的精确第四字段。原因是 [b0.pj](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/feature/emoji/b0.smali#L1949>)只在原生 `F0.e=false` 时写 `imgPath`；[x4.e](</storage/emulated/0/Download/wechat8078_decoded/smali_classes11/com/tencent/mm/storage/x4.smali#L300>)生成 `self:time:flag:md5:...`，[解析构造](</storage/emulated/0/Download/wechat8078_decoded/smali_classes11/com/tencent/mm/storage/x4.smali#L90>)也按第四字段读取。该检查不用猜测文件路径。

一旦尝试原生 `Y`，token 保留 `attempted/partition/baseline`；即使原生异常或提交核验失败，同 token 后续显式发送只复核原检查点，绝不重放 `Y`。失败选择仍由当前回复持有；重新选择才能建立新的发送意图。true 仅证明新本地记录提交，不证明服务器接收或网络送达，也未证明与其他原生发送者同时发送同一贴纸时的全局归因。

## 生命周期及资源归属

构造和反射解析在工作线程；`open/setVisible/close` 在主线程；显式发送复用好友直达已准入的唯一串行 worker。适配器没有新 Hook、线程池、Handler、post、定时器或轮询，没有独立 owned 句柄，聚合进 Runtime 的既有 owned 清理责任。自身持有一个面板、两份回调 Proxy 和一个当前选择；搜索 Dialog 属于该原生面板。worker 已借用的原生对象须保留到实际退出，`discard` 只释放对应 token，不清除后继选择。

[原生构造](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L321>)遇到 `FragmentActivity` 时通过 [lv5.f5](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/lv5/f5.smali#L30>)添加生命周期 observer，原生 destroy 未移除该 observer。适配器传入 `ContextWrapper(activity)` 保留资源、主题和窗口服务，由 Runtime 显式管理生命周期，避开这项隐式注册；实际搜索窗口／上下文行为仍待 Android 验收。

原生 listener 在 [onAttachedToWindow](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L913>)注册；[IListener 构造](</storage/emulated/0/Download/wechat8078_decoded/smali_classes11/com/tencent/mm/sdk/event/IListener.smali#L49>)本身不注册。原生实例返回后即写入适配器所有权，再配置 setter，后续失败仍可保留清理。`Panel.close` 先失效和清空回调，再 dismiss 本实例搜索 Dialog、移除自己的 View，调用原生 `a():void`。

[原生 a()](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali#L451>)先置 `h=true` 再移除监听、清理 manager 和保存最近使用。由于异常可能使再次调用提前返回，适配器仅在自己的 destroy 已抛错后，于重试前将本实例 `h=false`；失败面板继续持有，`cleanupComplete=false`，阻止新面板越过旧清理债。[manager.c](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/com/tencent/mm/view/manager/d.smali#L1303>)清理本实例监听；[sr.x0.a](</storage/emulated/0/Download/wechat8078_decoded/smali_classes8/sr/x0.smali#L30>)清理本列表生命周期。共享 [je5.c.onDestroy](</storage/emulated/0/Download/wechat8078_decoded/smali_classes12/je5/c.smali#L1179>)为空，其保存操作委托原生 recents 服务，没有借此销毁群面板监听。

模块没有新增工作线程不表示原生服务没有工作：原生 Recycler／model／图片服务及发送上传仍有内部执行与缓存。native View／图形、服务缓存和长期持有的实际代价尚未测量；owned 聚合和预算是模块准入责任，不是“原生零占用”或 RAM 实测结论，完整资源结算由父整合审查记录。

## 已执行编译与验收边界

冻结的 383 行适配器（包含可见性门禁、隐藏前失效、发送前原生 md5 一致性检查）已执行单文件直接编译，任务 `bash-51c21371c6af42cc` 完成且已收取退出码 **0**。使用 Kotlin 2.4.0 `K2JVMCompiler`、JVM target 17、`-no-stdlib -no-reflect`，classpath 为真实 Android SDK37、Kotlin stdlib 2.4.0、annotations 13.0 和已有生产 SDK／依赖符号；只重编本适配器，没有重建全部依赖。

已收取的冻结结果在此持久归档：

```json
{
  "source_lines": 383,
  "kotlin_returncode": 0,
  "git_diff_check_returncode": 0,
  "new_source_trailing_whitespace_lines": [],
  "compiler_log_empty": true,
  "gradle": false,
  "apk": false,
  "scope": "single adapter; cached production SDK and dependency symbols"
}
```

原始临时回执为 [compile-freeze-result.json](</tmp/nice-friend-direct-nativeemoji-20261202/compile-freeze-result.json>)，本页保留关键输入、检查对象和实际结果，不以临时文件作为唯一证据。上述冻结结果归档时没有重跑编译；其后独立行为检查的实际执行范围如下。

## 独立反射行为检查

[检查脚本](../../../../scripts/check_friend_direct_native_emoji.py)运行当前真实适配器、Store、HostDirectory、HostEnvironment 和 MessageStorage，并使用真实 FeatureContext／FeatureRegistry 生命周期及已有生产 SDK 依赖。[独立检查入口](../../../../scripts/fixtures/friend-direct-native-emoji/FriendDirectNativeEmojiChecks.java)与[原生声明及行为替身](../../../../scripts/fixtures/friend-direct-native-emoji/native.py)共同保留在仓库；没有 Nice 生产替身。脚本导出 `extend(fixtures)`，供完整 Runtime 检查复用同一套 Android／3180 反射声明：保留 `ph5.n0` 原图片分派及 timing callback，已有 `e9/f9` 的字段方法保留，消息查询只增加表情 SQL 分派。

独立检查入口可按下列方式运行，`--work` 使用新的空输出目录；需要已完成的生产 SDK 及现有 Kotlin／Android SDK37 依赖：

```sh
python3 scripts/check_friend_direct_native_emoji.py \
  --sdk /tmp/nice-friend-direct-quick-reply-final-20261202/sdk \
  --work /tmp/nice-friend-native-emoji-fresh
```

首次执行的 Kotlin、Java、177 份共享 platform 声明和检查入口编译均退出 0；运行退出 1，原因是旧 Context 替身每次 `getTheme()` 新建对象，检查却要求主题对象身份稳定。修正仅为独立检查宿主提供固定 Theme，并保留 ContextWrapper 委派断言；冻结生产适配器及共享原生声明没有改动。原始失败保留在[首次回执](</tmp/nice-friend-native-emoji-behavior-20261202-1/result.json>)与[失败日志](</tmp/nice-friend-native-emoji-behavior-20261202-1/runtime.log>)，不将该次运行记为通过。

最终任务 `bash-06b0a5ccc21a4505` 已收取退出码 **0**：仅以 `javac --release 17` 重编修正后的独立检查入口，复用上述 Kotlin／Java／platform 产物；复用前逐项核对五份生产源码、共享原生声明和 177 份生成 platform 源文本未变。最终检查入口编译、运行均退出 0，driver 在编译及运行期间未变，得到 **170 项断言／16 个场景**。原始[最终回执](</tmp/nice-friend-native-emoji-behavior-20261202-2/result.json>)与[通过日志](</tmp/nice-friend-native-emoji-behavior-20261202-2/runtime.log>)的关键结果在本页持久归档：

```json
{
  "reused_kotlin_compile": 0,
  "reused_java_compile": 0,
  "reused_platform_compile": 0,
  "reused_production_sources": 5,
  "shared_fixture_count": 177,
  "changed_shared_fixtures": [],
  "final_driver_compile": 0,
  "final_runtime": 0,
  "driver_changed": false,
  "assertions": 170,
  "scenarios": 16,
  "production_substitutions": false
}
```

通过范围包括：

- 独立 `ContextWrapper`、浅深主题参数、`hg extends g7`、原群面板／回调保持、原生 Send 隐藏及 `k0.d()` 不转发；文字／删除／关闭按当前回复回传，选择本身不发送、不查询消息。
- 初始隐藏、隐藏中的同步回调、隐藏后迟到回调、非主线程、当前回复失效、真实 FeatureContext 关闭及面板关闭后的旧 Proxy 均不修改草稿；失效回复仍可隐藏面板。
- 显式发送向固定好友调用精确 `Y` 合同，拒绝错误收件人、群和主线程发送；原生具体对象及合成 payload 身份保持，非具体 `IEmojiInfo` 走复制构造选择路径，discard 后不能再提交。
- 真实分表基线、新 ID、type 47、`isSend=1`、talker、`imgPath` 或正文第四字段 md5；旧行、错收件人／类型／方向／md5／字段／分表、多匹配及第九条记录拒绝，八条内恰一匹配通过。游标全部关闭。
- 原生调用异常、after 核验异常及晚到本地行：同 token 重试只复核旧检查点，`Y` 次数不增加；分表变化拒绝，异常后 busy 不滞留。
- 原生 destroy 提前置 `h` 后失败仍保留清理责任并阻止新面板，重试真正执行 destroy；搜索 Dialog dismiss 失败也保持未完成，重试成功且不重复已完成的 destroy，清理期间旧回调失效。

这是当前 Nice 生产逻辑的 JVM 检查。Android／3180 方法体、线程身份和消息 SQL 结果是显式替身；SQL 使用有界内存行及精确谓词检查，没有运行 WCDB／SQLite 引擎。完整对象检查验证适配器不丢弃原生实例或 payload，复制分支验证调用选择，不把替身复制构造当作微信所有元数据字段的执行证据；字段复制范围仍依据前述原生方法体。该专项不替代完整 Runtime／Album／UI 整合检查。

Android/R8、ART、真实上下文／搜索窗口、面板尺寸／像素／触摸、真实本地提交／服务器送达及至少 60 分钟同条件性能均待验收。本子任务未运行 Gradle／APK、操作手机或微信、追踪 CI、暂存、提交或推送。

相关记录：[回复窗口 UI 实施记录](../quick-reply-20261202/UI.md)、[本轮父整合审查](REVIEW.md)及[此前快捷回复整合审查](../quick-reply-20261202/REVIEW.md)。此前 12 项文字表情／独立系统媒体选择页属于历史实现，不能充作本轮完整原生面板的验收结果。
