# 群员头衔移植审查

## 基线及范围

- 初始 Nice：`dev`，`b8978da`，工作区干净。
- 按用户“推送前重新拉取远端”的要求，执行 `git fetch origin dev`，并在未丢弃移植修改的情况下 `git merge --ff-only origin/dev`，基线更新到 `19226a5`（Nice 1.0.92／101）。包含 `e534e48` 莫奈滚动与首帧修复、`19226a5` 同帧预绘制收尾修复。
- 只读参考：`vip772/pl`，`dev` 的 `678d1bf887926c077eceacdd17f0989f3bd402dc`。
- 用户授权范围：将“群员头衔”移植至“功能 → 群聊功能”，保留业务行为，二三级使用 Nice 主题，修复可确认边界；不修改参考仓库。
- 不运行 Gradle、不构建 APK、不操作手机、不追踪 CI。最终版本与提交、验证输入以交付记录为准。

## 原版调用链及保留项

原版 `MemberTitleFeature → MemberTitleRenderer → NativeGroupNicknameGate + ChatNameDecorationLayout`；角色来自只读 `chatroom.roomowner` 和 `roomdata` 成员 `roomFlag & 0x800`；点击徽章进入单人名称／背景／前景编辑。

完整迁移十三个标量：enable、show_member、三个角色名称、四类背景色、四类前景色。单人覆盖保持每群每人独立，收敛进第十四个统一配置字段，备份与校验均由 Nice schema 管理。保留自定义名称、独立颜色优先级、普通群员隐藏规则、ARGB 和两色渐变、本人／发出消息排除、原生昵称开关优先，以及取消／保存／单人重置语义。

没有迁入旧项目 SharedPreferences、FastKV、Miuix、全局渲染器或 legacy API82/XC_MethodHook。全局设置使用 Nice Compose；宿主单成员编辑只使用受本功能生命周期管理的原生主题弹窗，不设置宿主 decor 的生命周期 owner。

## 目标与协作

微信版本 3180，进程 `com.tencent.mm`，使用宿主 Application 实际 ClassLoader。安装前按类型校验全部目标；不匹配则由功能框架回滚并保留失败状态，不猜别名或选择第一个 DEX 候选。

| 目标 | 签名与阶段 | 接入 |
| --- | --- | --- |
| 昵称绑定 | `com.tencent.mm.ui.chatting.viewitems.b0.p(h0,gk5.d,com.tencent.mm.storage.e9,String):void` | `FeatureContext.modify`；原生绑定前恢复本代旧属性，成功后添加当前身份头衔，宿主只执行一次、宿主异常透传 |
| 原生昵称开关 | `com.tencent.mm.ui.chatting.component.q2.w0():void` | `FeatureContext.modify`，成功后读取 `q2.e:boolean`，关闭时隐藏，刷新时合并重读；不改变原生 flag |
| 数据库插入 | `SQLiteDatabase.insertWithOnConflict(String,String,ContentValues,int):long` | 仅成功只读 `after` |
| 数据库更新 | `SQLiteDatabase.updateWithOnConflict(String,ContentValues,String,String[],int):int` | 仅成功只读 `after` |
| 数据库删除 | `SQLiteDatabase.delete(String,String,String[]):int` | 仅成功只读 `after` |

后三项限定现有 `android.database.sqlite`、`com.tencent.wcdb.database`、`com.tencent.wcdb.compat` 三个精确声明，共最多九个订阅，未增加公共物理目标上限。业务观察只读取表名及操作结果，`chatroom` 变动合并为后台失效／查询，不持有回调参数或数据库对象。

昵称声明及 flag 依据来自 pl 的 `NicknameWidthFeature`、`NATIVE_GROUP_NICKNAME_VISIBILITY.md`、`GROUP_NICKNAME_WIDTH.md`；本轮没有重新读取原 APK/DEX。binder 的 static 修饰符不凭摘要猜测，反射取得实际目标；回调仅用四个实参。`h0.userTV:TextView`、`gk5.d.x():String`、`gk5.d.a(Class)`、`e9.field_isSend:int` 与 `q2.e:boolean` 均在安装阶段查找并校验，不在每次绑定扫描字段。

### 同目标与间接影响

- 昵称 binder 与 flag 刷新未发现既有 Nice 修改所有者；没有新增全局 `TextView.setText`、Adapter bind 或视图树扫描 Hook。
- `SharedDatabaseWrites` 新增的 `member_title` 只能进入成功观察入口；修改型入口仍拒绝。原有防撤回、朋友圈防撤回、红包及置顶分组保持独立所有权。
- 同一写入的正常轨迹为：防撤回 → SNS 前置 → 红包前置 → 宿主 → 置顶分组成功观察 → 头衔成功观察 → 红包后置 → SNS 后置。短路不误报成功，原生异常不通知成功观察；观察异常不重复执行宿主。
- 新旧观察器最后关闭失败保留物理目标和额度，重试成功前不允许另一入口覆盖。未知所有者、错误重载和跨入口修改仍拒绝。
- 莫奈使用文字颜色 setter 和独立背景／预绘制链，头衔只修改精确昵称内容，徽章 draw 临时 Paint 全部恢复。消息详情、艾特／复读使用各自已审查的其他绑定目标，没有扩大其白名单。
- 目录复用已有 `DIRECTORY` 租约，但新建私有只读 `MemberTitleDirectory`，不改变公共 HostDirectory 旧方法及数据库写入。账号或数据库身份替换会请求本功能重装，不复用旧账号结果。

## 定向修复与开销

1. 不复制原静态 WeakHashMap 的 value→View 强引用链；行表弱键、值和点击 span 不持有 View／Activity，最多 128 行，关闭逐项清除。
2. 行属性写入前登记所有权，比较恢复文字、可见性、省略、行数、滚动和点击属性；不调用具有额外副作用的 `setSingleLine`。原生 flag 的 GONE 独立记账，原生开关重新允许后可恢复，关闭时尊重最新原生开关。
3. 每次原生绑定先退休旧身份；包括私聊、本人、发出、无效成员。异步刷新与点击按精确 binding/room 校验，不把旧昵称写入复用行。编辑窗保留固定群／成员目标，不因为昵称行正常重绑而失去保存能力。
4. 全局设置变更重建不可变快照并刷新已跟踪行，避免源实现仅监听 enable 导致颜色／名称保存不刷新的缺口；不因此重装 Hook。
5. 颜色编辑保留 alpha；名称沿原八 UTF-16 单元上限但不拆代理对。坏备份严格拒绝，不静默丢弃记录。
6. 单人保存用相同配置锁下的比较合并；同人字段变更提示冲突，其他成员／群／全局设置不被旧表覆盖；停用拒绝新提交。
7. UI 绑定只读内存，按群批量取得角色；缺省显示名只为需要兜底的成员后台查询。主队列最多八个按键合并回调，任务最多三个；无轮询。失败工作不通过刷新回调自激重试，下一真实事件才可重试。
8. 工作批次交接、数据 epoch 和发布互查，缓存及姓名集合有真实总量限制；关闭、旧 epoch 和换账号结果不能发布到当前行。
9. 单成员编辑不将新生命周期 owner 写入微信 decor。主窗和颜色子窗均有关闭边界，颜色草稿取消不落盘，关闭后的 UI 回执不再应用。
10. 保留源项目对已绑定预取行的异步回填：未附着不等于绑定失效，不再仅因 `isAttachedToWindow=false` 删除当前房间、当前身份的有界弱记录。新增“冷缓存绑定 → 未附着时完成查询和主线程回调 → 直接附着、不重新绑定”的真实安装器用例；修复前候选代码在预期断言失败，见 [失败对照](prefetch-old.log)，修复后完整安装器回归通过。编辑入口仍要求实际附着，旧房间／旧身份隔离不变。

资源预算和功能说明见 [MEMBER_TITLE.md](../../MEMBER_TITLE.md)。这些容量是准入上限，不代表已量化性能收益；首个角色快照未就绪时先保留原生昵称，后台完成后补头衔。关闭后重新开启依赖有效原生昵称绑定，不复用上一代已失效的原生组件状态。

## 本地验证与限制

本轮曾在集成前捕获并修正：Kotlin constructor loader 作用域、实例／静态 configure 描述符冲突、成员标识空白未严格拒绝、角色 trim 和重复记录降级、原生 GONE 恢复、部分 setter 写入清理、工作批次丢尾，以及新增功能后旧目录总数断言需从 28 更新到 29。早期缺少尚未落盘 Editor 的编译不计通过。

最终命令、退出码、输入指纹与日志登记在交付验证文件。验证包括 core／角色解析、成员 CAS 协议、共享数据库真实适配器、实际行／徽章逻辑及项目回归；Android 平台、原生微信方法体由明确 JVM 替身提供。真实全树 SDK/API102 和 app Compose 编译负责类型正确性。

### 最终结果

基础冻结批次 **12／12 退出 0**，1183 项 Java／Kotlin／Python／构建脚本／XML／ProGuard／CI 输入前后一致，记录见 [validation.json](final/validation.json)。

| 检查 | 命令／结果 |
| --- | --- |
| 配置及角色解析 | `python3 scripts/check_member_title_core.py`，0 |
| 单人并发配置事务 | `python3 scripts/check_member_title_protocol.py`，0 |
| 精确数据库共享及 720 组启停组合 | `python3 scripts/check_member_title_database.py`，0 |
| 实际行／徽章及部分写入恢复 | `python3 scripts/check_member_title_rows.py`，0 |
| 实际安装器及 20 轮启停 | `python3 scripts/check_member_title_installation.py`，0 |
| 项目／配置／框架／生命周期 | `python3 scripts/check_project.py`，0 |
| 完整莫奈（含远端新首帧／滚动回归） | `python3 scripts/check_monet.py`，0 |
| 全树 SDK/API102 及既有运行时共享行为 | `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py`，0 |
| 全 app 设置界面 Compose 编译 | `python3 scripts/check_payment_page_sdk.py`，0 |
| SNS 实际消费者 | `python3 scripts/check_sns_recall.py`，0 |
| 置顶分组实际消费者 | `python3 scripts/check_pinned_groups.py`，0 |
| HostRuntime 状态／配置通知与新字段 | `python3 scripts/check_host_runtime_status.py`，0 |

基础批次后，仅修改 `MemberTitleServices.refreshRows` 的未附着判断及新增对应安装器断言。修复前真实移植候选已在新断言失败，原始日志保留；修复后重跑完整安装器和全树 SDK/API102／既有运行时共享行为，两组均退出 **0**，再次冻结的 1183 项输入没有漂移，见 [prefetch-validation.json](final/prefetch-validation.json)。其余基础检查对应的功能逻辑和接口未变，保留原始有效证据；不把早期过期快照编译或失败夹具计入通过。

最终 SDK 复验编译 413 个真实 core/runtime Java 和 227 个 Kotlin 源码；编译阶段没有生产替身，后续 JVM 行为阶段的平台／原生入口替身边界仍保留。实机尚未执行。

首次推送因现有 OAuth 凭据没有工作流编辑权限而被 GitHub 拒绝。已撤回非必要的 `.github/workflows/android.yml` 改动，工作流保持远端原样；三个可移植 Java 专项通过既有 `check_project.py` 入口调用。重新执行项目入口及其中全部回归退出 **0**，1183 项输入没有漂移，应用与运行时代码未再变化，见 [delivery-validation.json](final/delivery-validation.json)。

待验收：Android/R8 构建、真实 ART Hook、昵称显示与触摸、群主／管理员变更、企业互通群、连续启停和账号切换、多功能同开、帧耗时／CPU／GC 与至少 60 分钟长期内存。未做原 APK/DEX 重新验证，不以旧 pl 的可用反馈或 JVM 检查替代 Nice 新版本实机结果。
