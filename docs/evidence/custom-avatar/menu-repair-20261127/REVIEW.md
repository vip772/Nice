# 1.0.129（138）：自定义头像安装失败与紧凑入口修复

## 现场、授权和完成范围

- 用户要求：定位并精准修复开启自定义头像后各选项不生效，条目尺寸与项目同类一致，全部完成后提交推送。
- 基准：`/root/workspace/Nice`，`dev@9430470f9de4a3c8a4ae6a79c9ad7ff95263e08d`。开始时工作区、暂存区干净；联网 `git ls-remote origin refs/heads/dev` 与本地同哈希。未重置、清理、stash 或隐式拉取。
- 固定清单：①现场和规范、②定位、③修复与最终本地验证完成3/4；④以本记录随统一中文提交、实际远端dev同哈希和干净工作区核对闭环。不把实机待验收计为成功。
- 用户附件只用于定位，不复制原始日志、联系人或其他用户数据入仓库。附件反复出现 `feature.lifecycle.custom_friend_avatar: IllegalStateException @ ...AvatarMenu.reload:123`；另有一条 `floating_home_bar` 拒绝错误，本轮不把它归因于头像或擅改底栏。
- 来源 pl 仓库只读；原生合同复用本目录上级已核验的3180证据。本轮未重新反编译用户故障APK，也没有匹配故障APK的R8 mapping；日志行号不能直接等同当前Kotlin源码行号。

## 已确认的故障链与证据边界

完整链路保持：12项统一配置／附件备份 → 配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` → `CustomAvatarFeature` → `CustomAvatarRuntime.start()` → 原生加载／绘制、通知、桌面、菜单 → 本代比较恢复。

`CONVERSATION_MENU` 默认开启。旧 `CustomAvatarRuntime.start()` 在安装核心头像、桌面和通知Hook后，同步调用 `AvatarMenu.install()`；旧菜单在注册自己的Hook前同步 `reload()`。查询返回null、任一不合法身份、超过4096项或累计512Ki UTF-16单元均可抛错。该异常穿透安装器，`FeatureController.enable()` 使整代失效并回滚此前全部资源，因此菜单数据故障可造成“所有头像选项一起不生效”。

附件支持错误发生在菜单reload阶段，源码和真实旧生产类失败对照确认上述连带回滚缺陷；**附件没有异常消息、数据库或匹配mapping，不能唯一确认用户账号具体命中了哪条数据条件**，更不能声称已测得用户联系人数量。没有增加采集、上传联系人或高频诊断。

另外，旧正常路径存在的查询失败清菜单／后续恢复逻辑只覆盖异步刷新，不覆盖首次安装；本轮补齐这一缺口，而非吞掉所有安装异常。

## 精准修改

1. 首次联系人读取通过 `reloadSafely(null)` 处理：数据查询失败清空菜单资格并报告，核心头像安装不再因此回滚。Directory能力、数据库身份、查询方法、菜单字段、Hook及dismiss签名等结构定位仍在catch外；不支持合同、Hook安装失败仍按原框架失败回滚。
2. 快照保留原4096项／512Ki UTF-16单元边界，逐行检查本代有效性，跳过不合法／重复身份。越界时标记不完整，关闭Cursor，不抛整功能失败，也不扩大资源额度。
3. 对不完整快照未覆盖的当前会话，在既有合并worker中追加参数化 `username=? AND (原好友或群聊谓词) LIMIT 1` 查询。必要时从快照移除旧项再纳入当前项，保持原数目／字符边界，不把“大账号”变成功能限制。已查询目标（含不合格／失败）不自主循环重试；后续真实长按／resume事件可重新查询。
4. worker仅捕获会话标识，不保留Activity／Menu；借用原主线程 `menu` 更新槽校验当前弱目标。查询期间换菜单会补查当前目标，关闭和旧代回调保持active隔离；发布前再次核对数据库wrapper身份，变化请求原框架重装。
5. 自审及独立只读审查发现中间稿每次刷新都会重建MenuItem，可能使原生持有的点击对象失去身份绑定。新增失败对照后收窄为：只有“当前资格”与“本功能项是否存在”不一致才增删，同资格刷新保留同一个对象及一次性点击身份。原生菜单groupId、其他行、调用次数和异常传播保持。
6. 只修改 `CustomAvatarPage` 的头像分类页内“自定义头像”卡片：由Switch外上下各16dp改为 `heightIn(min = 52.dp)` 加水平16dp，与 `FloatingFeatureRow` 一致。未改顶层分类入口、各设置开关、编辑器、头像预览或已配置名单样式；原开关和导航保留。
7. 源码版本递增至1.0.129（138），未运行Gradle或构建APK。底栏及其注册优先顺序未修改。

## 原生目标、独立性与兼容

- 支持条件保持微信8.0.78（3180）、主进程 `com.tencent.mm`、Application宿主ClassLoader；使用原生API102，无兼容桥。
- 菜单仍是 `com.tencent.mm.ui.conversation.s3.onCreateContextMenu(ContextMenu,View,ContextMenuInfo):void` 成功后添加本功能项；`q3.onMMMenuItemSelected(MenuItem,int):void` 仅消费本代实际持有的MenuItem；`s3.onDismiss():void` 成功观察清显示弱引用、保留有界待点击身份。
- [native-declarations.txt](../native-declarations.txt) 直接记录 `s3->onDismiss()V` 为public声明，静态证据不支持“继承找错方法”假设。夹具改为 `getDeclaredMethod` 对齐生产合同，未放宽真实定位。
- 无新增／替换／移除物理Hook，无共享白名单或通用管理器变更。其他内置菜单使用chatting目标，不是本菜单Executable；查询只读，不写数据库或消费其他功能事件。
- 关联理由沿用[原接入审查](../REVIEW.md#独立性与兼容)：setter与莫奈／沉浸观察相交，平台通知与支付通知发布间接关联，菜单与其他Directory消费者共用能力和SharedTasks。实际头像suite保留双向启停、80次切换、安装失败和独立关闭；不冒称完整莫奈／沉浸业务或任意可信脚本实机共存通过。
- 账户边界保持：比较数据库wrapper身份；同一wrapper在账户切换时被复用的宿主行为未获新设备证据，依赖原有resume／菜单刷新更新资格，不能承诺异步刷新前不存在旧快照窗口。

## 资源核算：不扩额、不削减业务

本轮未改 `FeatureDefinitions`、`FeatureBudget`、`FeatureResourcePlan`、共享管理器或图片Owner。预算是准入权重，不是RAM实测；最终生产编译报告见 `budget.log`。

| 类别 | 修改前 | 修改后 | 实际持有与边界 |
| --- | ---: | ---: | --- |
| 本功能缓存权重／条数 | 52MiB／2 | 不变 | 图片44MiB（32MiB可达债务＋12MiB工作区），状态8MiB；快照和当前标识仍在原元数据范围 |
| 快照身份／字符 | 4096／512Ki UTF-16 | 不变 | 新旧快照短暂共存，当前单条结果不在上限外累加；无账号全量无限列表 |
| 修改／after订阅 | 11／1 | 不变 | 全选路径11修改＋1dismiss观察，不将候选并集当实时计数 |
| 通用／转交句柄／代际槽 | 24／8／26 | 不变 | 原目录租约、图像及恢复所有者、监听均保持 |
| 后台任务槽／全局线程 | 2／共享2线程 | 不变 | 菜单CAS单在途，与图像后台共用原FeatureContext额度；不另建线程池 |
| 宿主能力租约 | 2 | 不变 | Directory及DEX备用 |
| 主线程更新／恢复槽 | 2／1 | 不变 | 复用refresh／menu合并槽和原恢复槽；无轮询、定时器或额外唤醒 |
| 全局缓存申报／上限 | 437878784B／438304768B（418MiB） | 不变 | 未减少其他功能额度，未扩容；最终值以生产预算报告复核 |

拒绝、未接收资源归还、部分安装失败回滚、卸载／恢复失败保留计费及重试、旧代在途未退出不提前释放沿用真实生产管理器与现有头像回归，不因本轮错误隔离而放松。菜单数据库错误只影响菜单资格；真实结构、资源或物理Hook安装失败仍可回滚整个头像代。

## 验证、失败记录与有效输入

所有命令在本轮工作树执行；SDK／JVM／SQLite检查与Android实机分开。最终runner只在依赖声明除版本号外与基准一致且80条依赖锁SHA256相符时复用离线依赖；原AAR、重复类、全K2／Compose、javac与底栏字节码守卫不改。没有运行Gradle／AGP、APK、手机UI或追踪CI。

| 验证 | 返回码与记录 | 边界 |
| --- | --- | --- |
| 精确匹配基准生产SDK的旧失败对照 | 三种分别1，wrapper为0；[old-controls.json](old-controls.json)及old-startup／capacity／malformed日志 | 证明旧安装器null游标／目录超限／异常行的连带回滚；不是用户数据库复现 |
| 中间稿MenuItem身份对照 | 1；[intermediate-identity-control.log](intermediate-identity-control.log) | 证明无变化刷新也替换实际MenuItem；此中间稿不交付 |
| 初次修复回归 | 1；[avatar-first.log](avatar-first.log) | suite运行后检测到检查期间脚本变化；不计有效通过 |
| 第二次修复回归 | 1；[avatar-second.log](avatar-second.log) | 平台替身临时owner／Activity无原生存活关系，GC可使弱Activity消失；仅在夹具模拟真实菜单持有Activity，不改生产弱引用／不放宽恢复断言 |
| 第三次修复回归 | 0；[avatar-third.log](avatar-third.log) | 冻结当时的源码／夹具通过；之后补MenuItem身份回归，最终交付以重新冻结结果为准 |
| 最终项目／core／静态／SQL／行高 | 0；[project.log](project.log) | `python3 scripts/check_project.py`；含现有生命周期／配置／备份／预算与新SQL、52dp守卫 |
| 最终真实SDK／API102／Compose／javac | K2／javac均0；[SDK结果](sdk/result.json)、[完整日志](final-run.log) | 801项app/runtime/core/script-engine生产输入，80依赖、55 AAR、0重复类、底栏字节码目标守卫；不是AGP／R8或设备运行 |
| 最终头像真实生产安装器回归 | 0；[avatar.log](avatar.log) | `python3 scripts/check_custom_avatar.py --reuse-sdk /tmp/nice-avatar-menu-final-20261127`；80次启停、原失败／关闭／计费／通知／桌面，加本轮菜单边界与身份用例；平台及宿主传输明确替身 |
| 配置和媒体恢复 | 0；[restore.log](restore.log) | `python3 scripts/check_payment_restore_runtime.py`；原12字段／PNG、损坏／超限／失败保留／迁移套件；Android图像／SQLite等为替身 |
| 最终输入、依赖和差异格式 | 0；[final-results.json](final-results.json) | runner内7分项全0，1388项输入前后一致、依赖无漂移，`git diff --check`为0；后续只整理文档与交付证据 |

新增菜单用例覆盖：首次null游标时核心旧／现代头像继续替换；数据恢复无需重装即更新当前菜单；4096项／512Ki字符恰好到限及超限精确fallback；fallback后仍守原容量；异常行后合法好友可用；删除清资格；查询在途换当前目标；20次无变化resume保留实际MenuItem及dismiss后一次消费。实际SQLite执行生产SQL验证好友／自己／群聊条件、OR括号隔离、引号参数及注入文本、大目录快照有界和快照外目标删除。

## 实机待验收与提交交付

- 本地源码与检查通过不等于用户故障设备已经修好。真实PNG解码、ART Hook／隐藏字段、原生菜单动态更新和点击、52dp实际绘制／大字体触控、通知与桌面发布仍需用户复测。
- 冷通知保持立即原生透传、命中换副本，不延迟、不重发；“朋友圈通知”偏好仍没有Nice独立生产者消费，不把本轮修复表述为新增独立朋友圈通知能力。
- 同设备／宿主／刷新率下关闭、单开、关联同开、至少20次启停，以及至少60分钟内存、CPU、GC、线程／队列、帧耗时趋势待实机。不宣称零掉帧或量化RAM收益。
- 验收建议：升级后重启微信，开启自定义头像并给一个好友／群配置图片，分别核对聊天／会话／通讯录等表面；长按菜单保持打开并前后台恢复后点击；切换菜单开关确认不影响核心头像；关闭功能确认恢复。由用户操作，不由助手擅自点击微信。
- 最终允许检查收口后，按最新明确授权仅暂存本轮修改，统一中文提交，普通push `HEAD:dev`。不强推；远端若变化先核差异。提交和远端同哈希／干净工作区以实际Git回执为准，尚未执行前不预填成功。
