# 聊天无视撤回双版本复验

`dev2@b43f147b` 工作树，保留 1.0.139（148）。微信主进程的 `anti_recall` 在 8078 / 3180 与 8080 / 3220 均使用独立能力 `ANTI_RECALL`。两版正式清单、完整安装器、消息标记与共享订阅在离线检查中通过。缺少能力或切换到未知档案时，旧代失效并清理。没有给 3220 授予 `LEGACY_CONTRACTS`，也没有使用朋友圈能力替代聊天准入。

## 生效路径和声明依据

沿用「黑科技 → 无视撤回」设置、搜索、备份和运行时刷新。`HostRuntime.refresh` 应用配置，`RuntimeFeatures.register` 注册的 `AntiRecallFeature.install` 经 `FeatureRegistry` 在受管代内安装。两个公开安装入口均先查能力。主开关、保留自己撤回的消息默认关，提示与标记默认开。原提示文本和时间格式在隐藏时保留。六项配置进入备份，消息正文、账号、撤回记录不进入配置备份。

通过两版离线 DEX 声明、3220 的 Smali 和 `modelsimple.d1` 单类 JADX 输出核对。3220 接收入口位于 `classes11.dex` 的 `method_idx=61903`，可回溯到撤回 XML 分派和原生改写链。表中 `storage`、`modelsimple` 等隶属 `com.tencent.mm`。

| 路径 | 8078 / 3180 | 8080 / 3220 |
| --- | --- | --- |
| 接收撤回，实例 `c(String,long,modelbase.p0,String,String,String)` 返回 `void` | `b41.t` | `w41.u` |
| 消息、存储、会话分表、按本地 ID 更新 | `storage.e9`、`f9.Za(String)`、`f9.Qc(long,e9,boolean)` | `storage.f9`、`g9.mb(String)`、`g9.Sd(long,f9,boolean)` |
| 账号与消息查询 | `gp0.j1.x().f` | `zp0.j1.x()` 返回 `zp0.b0`，字段 `f` 为 `gg5.k0`，`B(String,String[])` 返回 `Cursor` |
| 本机处理、媒体和消息状态 | `rn3.p1.d(e9)`、`b41.aa.f(e9,boolean)`、`k1(int)` | `ep3.r1.d(f9)`、`w41.ba.g(f9,boolean,w41.ja)`，`j1(int)` 和 `setType(int)` 声明于 `lm.d8`，`v3()` 在 `f9` |
| 成功绑定与实际消息身份 | `xl5.g.h(vv5.s0,vv5.c,int,int,boolean,List)`，`am5.d.d → hn5.a.b` | `nm5.g.h(qw5.s0,qw5.c,int,int,boolean,List)`，`qm5.d.d → xn5.a.b` |

- 接收入口在原生改写前按原规则检查会话、服务端 ID 和本人措辞。无效参数和默认本人撤回直通。可选提示出错时仍保留已判定的拦截。开启本人保护时，`modelsimple.d1.onGYNetEnd` 读取 `e`、`f`，失败直通。成功仍执行原生完成，按当前线程和目标保护本地措辞、类型、存储、媒体与撤回事件。新版 `d1.J` 是静态方法，按消息参数匹配。`b1.run` 防止有效消息延迟覆盖，`c1.run` 保留视频重试及完成。线程作用域在 `finally` 恢复。
- 后台按会话分表和本地或服务端身份查原消息。标记按账号分文件，使用会话摘要及两种消息 ID，容量 8192，原子写入，恢复不产生新提示。启动时数据库未就绪，恢复前台可再次加载。提示按两种 `reserved` 身份去重，经 `LocalSystemMessages` 在原消息时间加一处插入，再核对返回 ID 和持久化身份。本人文案保持固定，其他消息沿用原模板和媒体占位文本。
- 两版 `viewitems.h0` 的 80 个直属类型各自与离线声明比对一致，按具体类精确选择。七个卡片映射从 `cs/b4/bf/w1/id/kb/kn5.d9` 变为 `hs/c4/cf/x1/jd/lb/ao5.w9`，对应 `b/clickArea/c/q/e/f/b`。不把新版同名 `id` 当旧版 `id`。安装时一次解析，行绑定不查库。优先使用有效的点击区域、虚方法容器、卡片和候选内容字段，忽略居中系统消息，复用和关闭时清理标记并保留宿主透明度。

## 共存、清理和资源

- 保留现有受管共享。行绑定先经过消息详情、气泡的修改订阅，成功后观察聊天时间及标记。`IEvent.e()` 为最终实例 `boolean` 方法，本机保护先于解除限制的成功观察。数据库写入先经聊天撤回，再经朋友圈防撤回。每版五个对端回调替身按两种开启顺序与两种关闭顺序各 20 轮，共 80 轮。先关聊天撤回保留对端目标，先关对端保留聊天撤回。另测本地提示两个所有者嵌套、跨线程隔离、异常退出及单独释放。未运行五个对端的完整业务。
- 旧代码先登记 `RecallNotices` 再登记依赖它的缓存，逆序清理时缓存过早检查 `cleanupComplete()`，全部工作已退出的首次关闭仍进入 `FAILED`。改为先登记缓存再登记所有者。队列运行期间仍保留计费，待 `TaskOwner` 真正退出再释放。提交被拒时归还未开始的工作，失败卸载仍持有原份额，需显式重试。没有增加线程、任务、Hook、缓存、会话槽或全局上限。
- 原声明 `FeatureBudget(16,32,32,8,4,64,1048576,4,3,2)`，会话 32 槽。两版全开替身均有 20 个物理目标，功能自身占 26 个通用句柄，另有共享分区 7 个，分别为本地系统提示 2、消息绑定 1、数据库写入 2、事件分派 1、聊天绑定观察 1。总计 33，功能 26 / 32。另核对 5 个受管资源、3 个成功观察、2 个作用域订阅和 3 个缓存项。撤回提示与恢复共用一个任务，含在途最多 64 条及 20 KiB，另保留 64 条完成身份，合计按 64 KiB 计费。
- JVM 合成字段下两版总缓存计费分别为 891904 B、891648 B。另按 3220 离线 `fields` 对 80 个直属类型和基类的 `(class_descriptor,name,type_descriptor)` 去重，共 670 项。基类 18 项中，经辅助字段过滤和父类核对至多保留 `stateIV`、`uploadingPB` 两项。保守按每类 3 项，并将其余 652 项全算作视图字段。记录数组、索引和临时空间 699392 B，加提示 65536 B，加行元数据 `4096 + 256 × (80 + 652 + 3 × 80)`，总上界 1017856 B，低于原 1 MiB 上限。这是现有计费算法的估算，未测 ART 堆。

## 可复现检查和回执

本次从仓库根目录运行，JDK 17，`SDK=/tmp/nice-dev2-entry-stage/sdk-final`，`R=/tmp/nice-recall-next-XA2kc5`，`TMPDIR=$R`，`NICE_GROUP_SDK=$SDK/runtime`。依赖含 `/tmp/join-json-20240303.jar`。重跑时为输出选新目录。以下正式命令均退出 0，日志位于 `$R`。

```sh
flock /tmp/nice-next-jvm.lock python3 -B scripts/check_anti_recall_profiles.py --sdk "$SDK" --work "$R/published2"
flock /tmp/nice-next-jvm.lock python3 -B scripts/check_recall_views.py
flock /tmp/nice-next-jvm.lock python3 -B scripts/check_local_notice_8080.py
mkdir "$R/core-checks"
flock /tmp/nice-next-jvm.lock javac --release 17 -cp "$R/published2/current" -sourcepath core/src/test/java -d "$R/core-checks" core/src/test/java/com/nice/mm/core/AntiRecallChecks.java
flock /tmp/nice-next-jvm.lock java -ea -cp "$R/core-checks:$R/published2/current" com.nice.mm.core.AntiRecallChecks
```

| 日志 | 结果 |
| --- | --- |
| `published1.log`、`published2.log` | 185 个当前生产 Java 输入定向 SDK/API102 编译，其他依赖复用，输入稳定。双版分别在独立 JVM 使用同一份生产字节码与正式能力清单。每版完整安装和共享共 1524 项新增检查，含缺能力、未知档案、配置重装、提示去重、标记恢复、账号切换、20 处物理安装失败与回滚重试、卸载失败保留及重试 |
| 同一日志的既有专项 | 接收和本人撤回各 20 轮，晚到回调、视频重试、64/65 队列及长输入拒绝、执行前取消与真正退出、8192/8193 条记录淘汰、损坏拒绝、重开与共享作用域 |
| `views.log` | 两版内容选择、虚方法、卡片和字段回退、初始零尺寸、绘制调用、内容替换、复用与清理 |
| `native.log` | 3180 保留 DEX 声明检查，两版生产本地提示适配器的时间、身份、实际 ID、异常与独立释放 |
| `core-build.log`、`core.log` | 使用第一轮的 `published1/current`。配置旧版补默认值、16 种开关组合的备份与存储往返、提示文本和时间格式保留、独立重开 |

准入前使用独立工作目录并追加 `--candidate`。`candidate1.log` 退出 1，Android 替身缺少 `Context` 继承。`candidate2.log` 退出 1，复现上述首次关闭缺陷。`candidate3.log` 退出 1，旧夹具把消息详情和气泡误当成功观察，改回生产使用的修改订阅。`candidate4.log` 退出 0，每版 1203 项新增检查。第一轮正式复验加入资源分区与逐位置故障用例。第二轮按两版 Smali 改用静态 `d1.J`，把状态、类型方法放回 `im.c8` 或 `lm.d8` 复测，断言成功时状态不变、失败时原调用执行一次。新版字段估算的临时记录为 `row-types.log`。未将宿主反编译文件或合成测试输出纳入仓库。

## 关联复验 · 输入框提示和聊天记录编辑

使用 `flock /tmp/nice-next-jvm.lock python3 -B scripts/check_chat_records_8080.py --manifest --sdk-classes "$SDK" --work "$R/chat-records-2"`。定向重编当前输入提示、编辑、相关悬浮和共享代码，其他依赖沿用 SDK。两版输入提示和编辑安装器使用正式清单。对端仅用共享回调替身，未验收完整对端业务或其自身宿主准入。

第一轮 `chat-records-1.log` 退出 0，但 8080 生成的 `ChatRecordChecks` 只运行了消息转发，原有三方日志高估了覆盖。按 `SharedForwardTargets` 当前声明，删除测试脚本将三方缩为一方的旧筛选。第二轮 `chat-records-2.log` 退出 0，核对两版生成的循环均保留消息转发、脚本插件和会话分析。每个对端两种开启顺序各 20 轮，验证菜单创建与点击两条回调、原生一次和独立关闭。还有 4 个输入区对端、提示与编辑双向启停 80 轮、13 个安装失败点、卸载失败保留与重试。

第二轮 8078、8080 主套件分别返回 24249、24308 条断言，包含等待任务退出时的检查次数，随调度变化。编辑修复每版 2466 条断言。另从生产实现提取会话预览条件，在 Python 内存 SQLite 执行 7 个案例，全部通过。

仅验收离线声明和合成输入下的定向编译、JVM 行为。本项未运行全量 SDK/Compose、Gradle、APK、Android/R8、微信 ART、真实 WCDB、实际消息或发送。真实账号切换、像素与触控、跨版本覆盖安装和至少 60 分钟同条件内存、CPU、GC 与帧耗时仍待验收。
