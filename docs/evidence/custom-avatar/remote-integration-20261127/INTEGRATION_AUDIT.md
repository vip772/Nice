# 头像接入远端整合：独立只读审查

## 范围与结论

审查日期：2026-11-27。审查工作树基于 `dev / origin/dev@2e3eff4469fbd6c7e9573d01468fdccf720db823`，应用版本字段为 1.0.128（137）。本审查只读生产源码、测试与历史证据，仅新增本报告；未修改生产/夹具/历史记录，未暂存、提交、推送、运行 Gradle/APK、操作手机或追踪 CI。用户已对主任务另行授权拉取适配后提交推送，本子任务本身仍为只读。

**在已检查的整合差异内，未发现头像源码/测试证据丢失、远端底栏修复被覆盖、预算越界或新的精确 Hook 目标冲突。** 已向主代理反馈一项应补的行为覆盖：真实 registry 的实际 apply trace 应包含头像。主代理已新增五功能/20轮的独立 trace 测试源码；本报告不把尚未亲自执行的测试或主代理其他验证提前登记为通过。Android/R8、ART、真实显示/通知和长期性能依然不属于本次只读结论。

## 1. 同步前后文件保留

只读核查主代理保存的同步前 SHA256 清单、148文件备份归档及当前树：

- 同步前清单共 **148 项**，归档同样含 **148 个文件**，归档未缺清单项。
- 第一轮整合后哈希核对：**148项全部存在、143项完全同哈希**。
- 唯一五项变化为开发约定、首页说明、统一功能定义、运行时安装器绑定和项目检查入口；均已逐项读取实际差异。专属头像 UI/设置/媒体/runtime/fixture/脚本与全部当时历史证据保持原SHA256，没有发现删除或替换。
- 五个共享文件的实际变化可解释：两份说明保留两侧历史并把旧“不提交”段标记为历史；功能定义保留远端底栏注释和原预算，只增加头像定义；运行时保留远端优先注册代码，只增加头像安装器绑定；项目检查入口保留远端新增守卫，只加入头像 core suite。
- 后续主代理可能按新提交授权追加当前交付文档；上述143/148是初次审查时点的保存性证据，不要求主代理永远保留历史交付文档原文不变，更不能把合法追加误报为丢失。

备份位置为 `/tmp/nice-avatar-integration-20261127T1200/`，清单与归档在仓库外；本审查没有把备份包复制进拟提交目录。未对索引来源作未经证实的 `--index` 推断：初始观察到部分 tracked 合并差异已在索引，属于主代理同步/冲突解决现场，本代理不改变索引。

## 2. 远端底栏修复完整保留

从 `c373e226` 到本次固定远端提交共有三个提交：精简设置/拖动与主题资源回滚、绘制重入及故障窗口隔离、冷启动安装顺序与恢复时机。

对这三个提交变更的 **34 项源码/测试路径**逐项比较当前文件与固定远端 Git blob（含删除项）：**31项完全一致**。只有上述统一定义、安装器绑定和项目入口三个共享文件存在已审查的纯头像增量。远端删除的动态重力高光实现文件在当前树仍不存在，未被旧树重新带回。

已进一步读取关键生产实现，不以“无diff”替代语义说明：

| 远端要求 | 当前源码依据与结论 |
| --- | --- |
| 底栏冷启动优先安装 | [RuntimeFeatures](../../../../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java) 91–100先注册底栏，再遍历目录排除底栏；代码与远端优先路径一致。 |
| 其余目录相对顺序不变 | [FeatureRegistry](../../../../core/src/main/java/com/nice/mm/core/feature/FeatureRegistry.java) 13–16使用LinkedHashMap、49–59依次登记、67–84顺序apply。头像仍是统一目录首项，因此安装顺序为底栏→头像→其余原有顺序；没有移动设置目录或依赖Map.ofEntries遍历顺序。 |
| STARTED恢复已建层级 | [HomeBarOwner](../../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarOwner.kt) 181–191不再额外等待pager attached，593–607先recover再传STARTED/RESUMED。缺原生层级仍直接退出。 |
| 绘制采样隔离 | [ViewBackdrop](../../../../app/src/main/java/com/nice/mm/host/homebar/ViewBackdrop.kt) 62–75及98–104由原生pre-draw采样；Compose绘制读取layer，不从Compose draw重入完整原生树。 |
| 外层绘制及窗口故障隔离 | [HomeBarHostView](../../../../app/src/main/java/com/nice/mm/host/homebar/HomeBarHostView.kt) 9–15在外层dispatchDraw使用guard并恢复Canvas；[HomeBarDrawGuard](../../../../app/src/main/java/com/nice/mm/host/homebar/HomeBarDrawGuard.kt) 11–24阻止同gate重入、故障后不反复绘制；owner 405–414只退役故障会话并延后原生恢复。 |
| Compose资源/关闭保持 | [ComposeHomeBar](../../../../app/src/main/java/com/nice/mm/host/homebar/ComposeHomeBar.kt) 131–170保留module资源、显式会话Recomposer及限定HomeBarContent调用，219–260逐项清理并在引擎未终止时继续计费。 |
| 颜色与原生图标tint | [HomeBarColorPolicy](../../../../app/src/main/java/com/nice/mm/host/homebar/HomeBarColorPolicy.kt) 24–29按Monet surface/accent/text类别分别选择容器/文字/图标，保留关闭类别的宿主颜色。 |
| 拖动合并与退出 | [DragTargetUpdates](../../../../app/src/main/java/com/nice/mm/host/homebar/animation/DragTargetUpdates.kt) 19–31一条CONFLATED消费者/逐帧取最新值，38–47关闭；[DampedDragAnimation](../../../../app/src/main/java/com/nice/mm/host/homebar/animation/DampedDragAnimation.kt) 177–185关闭手势及动画作业。 |

远端历史文档仍明确冷启动首显时延尚待实机、历史两次拒绝异常未定位。本审查没有把源码保留或既有用户对上一版本闪烁的确认转记为本次集成实机通过。

### 精确 Hook 与间接依赖

头像正常路径的11个修改目标：旧头像 `pluginsdk.ui.u.b(ImageView,String,float,boolean)`、`ds1.e` 构造/静态重绑/`draw(Canvas)`、桌面 `su1.c.f(Context,String,boolean,String)`、会话 `s3.onCreateContextMenu`/`q3.onMMMenuItemSelected`、通知 `NotificationItem.a(Context)`/`e0.b(tm.a)`、两个标准NotificationManager.notify重载；另有 `s3.onDismiss()` 成功观察。依据为 [AvatarTargets](../../../../runtime/src/main/java/com/nice/mm/runtime/host/avatar/AvatarTargets.kt) 和 [AvatarNotifications](../../../../runtime/src/main/java/com/nice/mm/runtime/host/avatar/AvatarNotifications.kt)。

底栏的实际修改目标为原生MainTab/TabsAdapter、原生BottomTabView、taskbar、FrostedContentView、两个会话列表滚动链；当前完整签名核对见 [HomeBarTargets](../../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarTargets.kt)。未与头像上述11个Executable重叠。新增外层dispatchDraw是模块自有View的override，不是另一个全局平台Hook，不应误报为头像draw冲突。远端已移除的tabClick/pagerSet修改也未恢复。

间接调用仍须区分：底栏pre-draw采样原生树可以触发其中头像Drawable绘制，头像依旧只是内存命中替换，不新增磁盘/解码到采样回调；二者同时消耗同进程CPU与图形内存，独立ID/额度不等于实测性能完全隔离。可信插件任意动态Hook依旧受现有独占规则限制，不作任意第三方兼容承诺。

### 注册trace覆盖发现

远端既有 [HomeBarRuntimeChecks](../../../../scripts/fixtures/home_bar/HomeBarRuntimeChecks.java) 1149–1156用完整当前catalog检查登记顺序，因此头像已受登记顺序断言约束；但1157–1167只启用底栏与三个聊天/颜色功能，实际apply trace没有头像。

已即时建议主代理做最小行为补验，而不改生产优先顺序。主代理已新增 [IntegratedRegistrationChecks](IntegratedRegistrationChecks.java)：选中5项含头像，断言底栏首位、头像位于其余目录首位、20轮apply、配置不变不重装和独立关闭不重装同伴。本人已读该源码，未执行；实际编译/运行退出码由主代理收集，不以本报告代替。

## 3. 当前预算与配置隔离

独立使用实际工作树全部core Java执行 `javac --release 17`，在临时目录运行反射读取生产FeatureBudget各record字段的预算报告，**编译及运行退出0**。临时报告类目录为 `/tmp/nice-integration-audit-budget-bl51dq73/`；没有全量SDK编译，没有写生产源码或历史预算记录。

| 资源声明 | 不含头像的当前36功能 | 头像增量 | 集成后37功能 |
| --- | ---: | ---: | ---: |
| modifyingTargets | 419 | 11 | 430 |
| handles | 1051 | 24 | 1075 |
| ownedHandles | 422 | 8 | 430 |
| observations | 32 | 0 | 32 |
| taskSlots | 58 | 2 | 60 |
| cacheEntries | 21793 | 2 | 21795 |
| cacheBytes | 383352832 B | 54525952 B（52MiB） | 437878784 B |
| capabilityLeases | 45 | 2 | 47 |
| afterTargets | 207 | 1 | 208 |
| scopedTargets | 4 | 0 | 4 |
| 含适配器的修改分区容量 | 480 | 11 | 491 |
| 含共享观察的句柄分区容量 | 1351 | 25 | 1376 |

全局缓存声明上限为 **438304768 B（418MiB）**，剩余 **425984 B（416KiB）**。所有类别均通过实际FeatureResourcePlan构造校验；没有因为本次整合另放大额度或降低旧功能申报。底栏仍18修改/23通用/3转交/0后台任务/34缓存条目/136MiB/2能力；头像仍11修改/24通用/8转交/2任务/2缓存条目/52MiB/2能力/1after。这些是准入声明及分区容量，不是实测RAM或实时安装数量。

底栏当前 **9个live配置**、头像 **12个配置**，字段前缀与激活开关各自独立。远端 [RetiredHomeBarSettings](../../../../core/src/main/java/com/nice/mm/core/config/RetiredHomeBarSettings.java) 10–15、24–35仅对四个精确旧底栏字段（页面顺序/隐藏页与动画/重力高光）做合法类型校验后丢弃，不做全前缀删除；[ConfigCodec](../../../../core/src/main/java/com/nice/mm/core/config/ConfigCodec.java) 68–83先执行精确退役迁移再全Schema校验，头像映射不会被该迁移清理。

[CustomFriendAvatarSettings](../../../../core/src/main/java/com/nice/mm/core/feature/CustomFriendAvatarSettings.java) 的12字段与统一INCLUDE策略保持同步前SHA256；媒体/归档/ConfigStore头像增量同样保留。既有底栏测试检查旧布尔迁移、旧page字段及无关设置保留，头像fixture检查12字段与两附件清洁安装恢复等；本只读审查不冒充本轮重跑这些suite。主代理负责整合后测试证据。

## 4. 拟提交内容与保密检查

检查采用 `git diff HEAD` 的tracked变化路径加 `git ls-files --others --exclude-standard` 全部未跟踪路径（因此不是只看当前暂存区）。在一轮产物快照共161文件、4672594 B，最大文件为约285KB的编译类SHA256 JSON；主代理验证继续产生证据，随后的安全扫描覆盖162个文本文件，数量差异为审查期间新增证据，不是文件丢失。

- 扫描内容全部为UTF-8文本，未发现APK/AAB/DEX/JAR/AAR/class二进制、图片、数据库、keystore/PEM/P12签名材料或ZIP/tar.gz工作树备份进入候选集合。
- 私钥头、GitHub/AWS/OpenAI式令牌、JWT、字面量密码/API key/access token及邮箱/可能真实wxid模式扫描 **0命中**，只输出分类与位置，不输出秘密值。版本文件中的签名配置读取环境变量，不含密钥值。
- 主要体积来自历史/当前输入哈希清单、完整编译命令、编译日志与针对性原生签名/方法证据；没有完整SDK缓存、运行媒体或用户聊天数据的二进制转储。存在重复前后清单/中断记录，属于可追溯证据；没有为了缩体积删除用户要求保留的失败历史。
- 启发式扫描不构成绝对“无秘密”保证；主代理最终暂存前仍应针对最终候选集合复核，尤其是后续新增日志。此报告仅覆盖当时观察到的候选内容，没有检查未来写入。

## 5. 返回码、未改动范围与交接

只读哈希/归档成员/固定远端blob核对、精确目标检索和最终 `git diff --check HEAD` 均成功；未发现未合并路径。一次blob比较初版把远端已删除的文件当作现存blob读取而退出1，改为按name-status对删除项验证“当前不存在”后成功；不是生产/编译失败，未删改文件掩盖结果。独立预算编译/运行退出0。

本审查新增文件前已两次确认目标不存在；只写本报告。未运行主代理已负责的项目/恢复/绘制/拖动/头像业务与完整SDK suite，不对它们预填成功。主代理应继续：收集五功能注册trace与整合后必要suite的实际结果、按新授权更新当前交付而保留历史快照、最终复核全部拟提交路径和Git回执。Android/R8、ART/真实首显/像素/触摸/通知/桌面及至少60分钟同条件性能继续标记待验收。
