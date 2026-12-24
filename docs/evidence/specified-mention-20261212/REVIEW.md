# 指定艾特：实现、兼容与验证

基准 `dev@f43bf824bd8a354a1e42f340371c9fed0af40d96`，Nice 保持 1.0.139（148）。接续时未暂存改动已备份于 `/storage/emulated/0/1-Nice备份/指定艾特-20261212/`。目标为微信 8.0.78（3180）`com.tencent.mm` 主进程，按宿主 ClassLoader 校验签名。

## 后续变更：隐藏艾特与艾特文本共存

自 `dev@a249734d` 后的共存改动起，3180 与 3220 均在指定发送预检期间先按微信手动名单识别正文，再合入指定名单。没有指定名单时不再屏蔽普通隐藏；仅保存指定成员不会改写同名手打文字。设置键、群菜单、账号隔离及引用语义不变。下面是早期 3180 实现快照，原文保留与回退规则以[双版本共存记录](../wechat-8080-next/MENTION.md)为准。

## 行为与宿主链路（历史）

- `mention_extension` 总开关、隐藏艾特及 `hidden_carrier=3` 共同门控。群聊长按菜单提供带图标的「艾特文本」；复用 Nice 群员选择页。搜索、头像、单选／多选；保存和清空只改账号／群名单。创建菜单不抢已占用的 ID，不重复添加；点击仅消费本功能绑定的对象，同号外部项透传。
- 普通文字有名单且预检通过才调用 AppMsg 发送器一次；内部 `type=1`、出站行 `16777265`，XML 转义不改变正文。手动名单和指定名单有序去重。无名单、拒绝准入、预检失败或特殊发送继续原生；调用发送器后结果不明确则提示，不重发。显式全体指令及表情艾特有独立路径。
- 引用保留 `ChatFooter.V0 → k0.I → … → k0.M`，不改写 `ou5.c1.f` 返回的被引用项来源；只处理当前作用域内匹配的出站行 `822083633`。样本显示 `k0.M → f9.yb(e9) → f9.Bb(e9,boolean)`；既有 `vu1.d1.a(e9):String` 序列化入口只补对应出站对象或账号／群／类型／本地消息 ID 匹配的记录。

| 3180 新订阅 | 阶段及语义 |
| --- | --- |
| `com.tencent.mm.ui.chatting.component.pm(om, boolean, String, com.tencent.mm.storage.y3, String, boolean, String, String, String, int, Map, String, String, tn3.f4, android.content.Context)` | 原构造成功后登记弱准入；不改参数，排除艺术表情异步工作（标志 4）。 |
| `com.tencent.mm.ui.chatting.component.pm.run():void` | 独占修改；一次性消费本代准入，预检失败保留原工作。 |
| `com.tencent.mm.pluginsdk.ui.chat.ChatFooter.V0(String,Integer,HashMap):boolean` | 独占修改；限定引用出站作用域，保留原结果。 |
| `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,android.view.View,android.view.ContextMenu.ContextMenuInfo):void` | 共享修改；原创建成功后加本功能菜单项。 |
| `com.tencent.mm.ui.chatting.viewitems.r0.onMMMenuItemSelected(android.view.MenuItem,int):void` | 共享修改；仅处理已认领的菜单项。 |

`f9.Bb` 与 `vu1.d1.a` 复用现有订阅。退役旧独立模式和 `qh0.p.C`、`x51.q.i` 两个来路目标。DexSQL、JADX 和 Smali 核对 3180 样本：`f9.yb`／`Bb`、`vu1.d1.a` 的实际定义在 `classes11.dex`，`kj5.i4.findItem(int):MenuItem` 在 `classes8.dex`。没有把其他 DEX 中的引用条目当声明，也未把不匹配的参考入口当作已验证目标。静态与 JVM 结果不证明收件端通知。

## 共享、回滚与资源预算

- 限 `mention_extension` 经 `FeatureContext` 接入可释放订阅，菜单经 `SharedForwardTargets`／`SharedChatBindings`。同点既有转发、脚本、会话分析、修改消息、语音预览；网格仅共享创建且在最外层读取所有贡献。宿主至多执行一次，原始异常传播；没有扩大到转发完成或其他菜单目标。关闭使旧代和迟到回执失效，失败卸载仍计费并可重试；部分安装失败回滚，不关闭其他艾特子模式。
- 旧艾特扩展槽 35、`(16,32,32,8,4,64,1MiB,4,4,2)`；旧独立文本槽 6、`(3,6,3,0,0,0,0,2,0,0)`。合并后槽 40、`(19,36,33,8,4,64,1MiB,4,5,2)`，不增加全局上限。总功能 67→66，修改额度仍 535，通用句柄 1363→1361，持有句柄 513→511，能力借用 71→69，成功返回阶段 251→252；观察 32、任务 147、缓存条目 22982、缓存字节 931538056／931570824、作用域 6 不变。
- 全开 JVM 安装就绪时会话槽 39、物理 Hook 23、通用句柄 30、持有句柄 7、观察 0、能力借用 1、成功返回 2、作用域 2、缓存 50 条／27648 字节，关闭归零。送出准入固定 16 槽，仅保留弱引用；出站补写有界计费、有效期 120 秒，成员快照 30 秒，不新建线程或轮询。该账本快照不是最坏输入测量或实机内存。

## 配置与往返

写 format 3、读 1／2／3，SQLite 版本 2、ZIP 外壳和附件类型不变。新增 `mention_extension.hidden_carrier`（0 或 3，默认 0）和 `mention_extension.specified_targets`；保留历史 `mention_text.enabled`，指定模式不写它。名单上限 256 KiB、512 群、每群 499 名。真实客户端、Provider、ConfigStore 针对单一账号／群执行比较并原子更新；拒绝和冲突保留原值。`f43bf82` 和候选均为 1.0.139（148）、format 3：旧开关开／关各验证直接存储升级、备份升级、旧版保存再升级、旧版导入编辑导出后再升级，共 8 例、每例 4 个既有附件。最低已发布兼容基线仍未建立，不能承诺 format 2 历史 APK 直接读取 format 3。

## 本地回执与实机边界

JDK 17，原始证据在 `/tmp/nice-text-mention-picker-20261212/`；关键证据和 Git 回执归档在固定备份目录。下列退出码均为 0。

| 检查 | 证据与范围 |
| --- | --- |
| `check_home_bar_ui.py` Android 37 SDK／API 102／Compose 全量编译 | `sdk-menu-final`；依赖锁校验、1073 个稳定生产输入、55 个 AAR 元数据；交付前复验输入身份。 |
| `check_game_emoji.py` 使用以上 SDK 产物 | `game-lifecycle-final`；真实 Nice 安装器，普通、手动、引用、选择和同号项、换号迟到回执、16 槽满载与复用、旧代，转发独立启停 40 轮、五点回滚与卸载重试。退役两目标后实测组合 89→87、117→115，原有物理句柄保持。 |
| `check_message_menu_grid.py --suite sharing` | `menu-owners-final`；2855 断言，生产共享适配器，7 个创建／6 个点击方，80 轮组合、双向启停、额度和清理失败，消费者及原生体为替身。 |
| `check_project.py`、`check_choice_ui.py` | `project-delivery`、`choice-delivery`；项目检查、核心策略、选择协议与生命周期。 |
| `check_payment_restore_runtime.py` | `store-final`、`store-evidence.json`；真实存储写入、授权与冲突检查、新旧版本往返；Android、SQLite、AtomicFile、PNG、IPC 为明确替身。 |

未运行 Gradle、未构建 APK、未操作手机或微信、未追踪 CI。Android Lint／R8、微信 ART、真实 Binder／平台存储、保留数据覆盖安装、成员界面显示、发收两端行为与至少 60 分钟同条件性能仍待验收。历史回执不能代替当前实机结果。
