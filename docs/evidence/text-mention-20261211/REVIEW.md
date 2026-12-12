# 艾特扩展 → 艾特文本

> 历史记录：本文的独立全群艾特模式已退役。当前行为与验收边界见[指定艾特记录](../specified-mention-20261212/REVIEW.md)。


基准 `dev@5e5d29a4dedf9e17c664b66bc60e70c71783f8e7`；Nice 保持 1.0.139（148），仅支持微信 8.0.78（3180）`com.tencent.mm` 主进程。上一轮表情艾特多选已由用户验收成功，本轮不更改其选择协议或发送代码。

## 行为及原生生效链

- `mention_text.enabled` 是独立默认关闭的开关，旧「启用艾特扩展」关闭时仍可设置和使用。Nice 主题复用原设置行，搜索和已开启列表可直达该页。配置沿 `ConfigStore`／`ConfigProvider` → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures`，不新增 IPC 或轮询。
- 仅处理当前群主动发送的普通文字、数字、符号：保留微信原本要发送的正文和文本消息类型，在同一条消息附本群真实成员名单（去重、排除本人和保留的系统账号，最多 499 名）。不插入可见前缀，不打开发送选择，不额外发消息；不使用管理员全体标记，不改变微信的权限、原生提交及发送限制。已有手动名单原样保留；旧全体指令开启时由原处理优先。私聊、目标重定向、特殊本地发送、独立／艺术表情、引用回复、图片、语音和转发不进入该增量处理。
- DexSQL 定位 `ChatFooter` → `k4.d/s` → `om.y0/A0` → `om.w0` → `pm`；JADX 和 Smali 核对真实声明、构造入参和 `m:String`／`n:String`／`p:Map`。新所有者仅三条修改：`pm` 精确文本任务构造、`pm.run():void`、`om.Q(int,int,Intent):void`（仅请求码 207 的艺术表情作用域）。不按标志位 4 排除普通粘贴，因为 `ChatFooter.K0` 的正常粘贴也可设置同一位。
- 构造不访问目录、不改正文，仅记录本代来源并保留既有源条目及其他 flags。原生工作线程借用捕获的账户数据库，查询 `chatroom` 的当前群名单，复核本人仍在名单及账户／数据库身份。失败、空名单、超限或读者满不调用原发送，不截成假全体，也不降级另发普通文本；退回一个合并的短提示。未验证输入框草稿恢复。宿主调用最多一次，宿主异常原样传播且不重试；成员快照与宿主实际提交不是同一事务。
- 传统：`pm.run` → `dy1.g.k` → `v51.r0(String,String,int,int,Object,String)`，在同一调用作用域中组装源并入库。PPC：`v51.r1.b` → `x51.y` 的 `PPCKey_Params` → `x51.o.i` 读取同一 builder 源并组装 → `x51.q.i` 经 `f9.Bb` 写入。修复框架：`oh0.c.a` 传到 `ph0.f.g`，`qh0.p.C` 经 `ex0.j0.r` → `f9.yb` → `Bb` 创建行，再更新源并通过 `ex0.j0.s` 写回。三条均以 flag 位 1 进入原生源处理。PPC/修复晚到回调由旧艾特扩展在指令或隐藏启用时拥有的两个精确作用域保留来源识别；只跳过针对这条本地自动名单文本的旧替换，其余分支（包括手动名单）不变。仅传原生名单字段，内部代际身份不写入消息源或日志。

## 资源、独立性及兼容

- 新功能 `FeatureBudget(3,6,3,0,0,0,0,2,0,0)`，6 个会话槽：3 个独占修改、1 个持有展示适配器的可延迟释放所有者、至多 2 个在途借用。无新线程、定时任务或缓存，反射描述符在安装时一次取得，不用 `HostReflection` 缓存。仅一条失败提示可排队，关闭取消；名单读取期间关闭先作废，旧代仍计费直到工作退出，不能挤占下一代。已由宿主接手的发送继续原生处理，尚未进入的旧任务不复用新代名单。
- 原艾特扩展全开组合曾实际触发 32 槽拒绝。将传统路径收回新功能本身，只留下两个确实跨线程／任务边界的旧作用域和一个受管指令登记：旧会话槽 **32→35**，旧 `FeatureBudget(16,32,32,8,4,64,1048576,4,4,2)`、缓存及共享白名单不变。该增量有确定的三个占槽调用，不扩大任何全局上限。定义 66→67；修改目标／通用／转交／租约准入总额 532/1357/510/69 → 535/1363/513/71；缓存准入仍为 **931,538,056 / 931,570,824 B**（余 32 KiB）。这些是资源准入，不是 RAM 实测值。
- 单次源名单至多 `499 × 256 + 498 + 12 = 128254` 个 UTF-16 单元；单个原始目录文本最多 256 Ki 个 UTF-16 单元，查询只读已绑定的当前群。两份同时在途工作集之外，交给微信的原 Map／消息行随微信原生队列释放；Nice 不持有其额外索引或清理任务。关闭、账号变化、游标结束和资源拒绝按现有机制处理，不涉及历史成员、附件、联系人导出或聊天内容日志。
- 新增 Boolean 键只保存设置，`BackupPolicy.INCLUDE`，默认 `false`；写 format 3、读 1/2/3，SQLite 版本 2，备份附件、宿主接口均不变。直接使用 `5e5d29a`（同为 1.0.139／148、format 3）和本次真实 Codec／ConfigStore 往返：旧存储和旧备份升级补默认值；新版开／关两态在旧版读取、编辑保存、导入导出后重新升级保留，每种状态 4 条路径，均验证共有的 4 个附件。平台存储／SQLite／PNG／IPC 为替身，不改变“最低已发布兼容基线未建立”。

## 验证与边界

证据目录：`/tmp/nice-text-mention-20261211/`；交付日志、验证回执及 Git 远端回执归档到 `/storage/emulated/0/1-Nice备份/text-mention-20261211/`。原生证据涉及 `om/pm.smali`、`footer-flags.smali`、`ppc-build/ppc-insert.smali`、`repair-build/repair-insert/repair-insert-delegate.smali` 与对应 DexSQL/JADX 文件，未将宿主二进制带入仓库。

| JDK 17 检查 | 证据与范围 |
| --- | --- |
| `NICE_SDK_OUTPUT=$w/sdk-delivery python3 -u scripts/check_payment_page_sdk.py` | `sdk-delivery.log/.exit`，1073 个稳定生产输入，真实 Android37 SDK／API102／Compose，无重复类。 |
| `NICE_GAME_SDK_CLASSES=$w/sdk-delivery NICE_GAME_WORK=$w/game-release python3 -u scripts/check_game_emoji.py` | `game-release.log/.exit`，按生产输入身份复用 SDK。实际模块安装器／资源管理器与三条宿主替身：正文、名单、边界、原生异常、2 读者／第 3 拒绝、安装回滚／清理重试、40 轮混合启停、PPC 跨线程晚到及修复框架先插后写。原表情／游戏和关联图同时验证，旧艾特扩展在全开图实测 14/16 个独占修改。 |
| `NICE_TEXT_MENTION_COMPAT_REPORT=$w/config-compat.json python3 -u scripts/check_payment_restore_runtime.py` | `config.log/.exit`、`config-compat.json`，8 个新旧配置往返及原配置恢复检查；验证后设置键、Schema 与存储读写链未变。 |
| `python3 -u scripts/check_project.py` 及从失败子项继续 | `project-release.log/.exit` 已通过前置子项，在类型夹具生成器处退出 1；修复该夹具后从 `check_feature_bindings.py` 续跑到最后一个子项（`project-resume.log/.exit`）。不重复前置已通过的检查，不以失败的整条脚本退出码充当通过。实际注册器另断言两个安装器收到同一实例。 |
| 同一 SDK 的附加安装图回归 | `graph-home`、`graph-media`、`graph-terminate` 记录：首页 123、媒体 88／含资料 98、快捷终止 120 个物理目标，独立启停及既有组合回归。 |

首次局部及组合失败记录保留：会话槽、无缓存所有者误用缓存型反射、raw Handler 守卫以及目录数量、旧界面门控断言与真实绑定的 JVM 夹具均已处理。未运行 Gradle、未构建 APK、未操作微信、不轮询 CI。设备上请在测试群分别验证开／关、文字数字符号原样只有一条、收件人实际收到艾特提醒、与旧指令／手动／表情共存。Android/R8、ART、真实 WCDB／网络送达、草稿行为及同条件长期性能均未验收，不能用 JVM 替身代替。
