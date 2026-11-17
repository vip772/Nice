# 朋友圈动态安装等待与恢复修复

版本：Nice **1.0.75（84）**。基准：`dev / 555539e3a885c5cf3f3feadf397440aad1f932e4`。恢复工作时已核对分支、HEAD、工作区、规范与未提交差异；联网远端 `dev` 当时同哈希，历史修改均保留。

## 范围与用户结果

用户最新确认**朋友圈评论防撤回正常**，本轮主要修复**朋友圈动态防撤回**。截图中的 `[已删除]` 属于评论，不能证明动态已显示默认文字。1.0.72—1.0.74本地检查通过不能覆盖用户动态提示仍失败的反馈。本版动态实机验收 **0/1**；评论沿用用户确认正常的行为，未修改评论生产算法。

旧日志曾记录 `feature.lifecycle.sns_anti_recall: c @ ...SnsDeletedPosts.<init>:213`。本轮找到了与该异常名及位置吻合、可由原生方法体和旧生产代码回归复现的安装阻断路径；没有用户那一次完整异常栈、服务器回包和UI执行关联，不能断言这是那次全部失败的唯一原因。原临时附件现已不存在，本轮未声称重新读取到附件。

## 原生依据与生产修改

微信8.0.78／3180的 `p4.Jj():f2` 在获取SNS存储前调用 `gp0.j1.b().c()`；`gp0.m.c():void` 在 `o()` 为false时抛出原生 `b41.c`，后者继承 `RuntimeException`。原生 `gp0.j1.a():boolean` 同时检查进程、核心对象、账号初始化状态和账号标志，可作为保守的就绪入口。逐文件核查的13项方法声明、行号和SHA256见 [native-inputs.json](native-inputs.json)；未递归扫描整个反编译树，未提交宿主二进制或用户数据。

Nice只有模块 `HostNotReadyException` 且安装资源全部回滚时才进入 `WAITING`。旧SNS安装器将 `b41.c` 作为普通错误交给框架，得到 `FAILED`，无法进入已有的启动等待计时恢复；`FAILED` 仍可能由之后的恢复事件重试，不能描述成永久无恢复机会。

本轮 `SnsAntiRecallFeature.install` 在动态开启时精确校验原生静态就绪方法与异常类型，未就绪发出 `HostNotReadyException`。检查通过后安装期间如果账号失效，只把**精确类为 `b41.c`** 的异常转换为等待并保留cause；其他错误原样上报。复用现有框架回滚和 `HostRecoverySignals` 的250／500／1000／2000／4000毫秒五次有界恢复；等待超过窗口后需已有Activity恢复等事件再触发，不新增无限重试。成功、关闭或不再等待时取消计时。

仅评论开启时走原启动路径，不查询新账号就绪入口，也不获取动态SNS存储。两个业务仍由现有一个 `sns_anti_recall` 注册安装器承载；同开且动态未就绪时，框架会回滚整个注册安装，等待恢复。本轮没有拆成两个注册ID，不能声称同开等待期间评论已独立保持安装。

动态删除动作、可访问性判别、正文CAS及MVVM业务代码保持原语义；`SnsDetailChecks`仅更正一行误导性注释。`f3.R` 保留原生通知表bookkeeping，宿主成功执行一次后才移除本ID的延迟删除项。`f2.L1` 返回独立行，`jk4.p.i1` 使用独立懒模型，因而继续保留正文CAS成功后的原生MVVM UPDATE和账户／数据库身份核对。

## 更正旧 `q2.I` 解释与测试

此前 `hint-repair/REVIEW.md`、功能说明及测试替身把 `q2.I(II)Z` 错读为OR表达式。本轮展开296—389行完整控制流，确认“错误且reason=0”跳转至 `cond_2` 并将返回寄存器设为false。正确等价式为：

```java
!((errType != 0 || errCode != 0) && reason == 0)
        && (object == null || object.Id == 0)
```

因此，`errType=4, errCode=-1, reason=0` **不能据此认定不可访问**。旧回归的该预期无效，不能作为微信原生语义证明。本轮修正替身和矩阵，对应拒绝显示用例改用reason=1且空对象，保留精确文案及恢复断言。生产原本直接调用宿主 `q2.I`，无需复制或放宽判据；传输／本地错误、外部请求、错误ID、账号变化仍不能生成新状态。旧证据保留历史快照并添加更正提示。

## 资源与兼容

宿主、进程、加载器和现有Hook完整签名沿用 [1.0.74登记](../improve-repair/REVIEW.md)。本轮新增的是**安装阶段直接调用** `gp0.j1.a():boolean` 与异常类校验，不新增／替换／移除Hook，不更改共享管理入口、白名单或预算。静态就绪方法返回类型／static修饰符及异常继承在安装前校验；缺类／错签名为真实失败。

资源声明保持：modifyingTargets=10、handles=30、ownedHandles=2、taskSlots=2、cacheEntries=128／cacheBytes=32768、afterTargets=3、session=32。正文队列64ID，详情最多2并发、32待办／每分钟32ID、同ID60秒冷却、15秒超时，近期阅读64ID。未新增线程、常驻轮询、磁盘索引、页面引用或业务缓存；新检查只发生在安装阶段。

关联依据是动态与置顶分组共享查询入口，动态与聊天防撤回／自动红包／置顶分组共享三后端写入口，启动恢复／状态使用公共生命周期。公共生产适配器未修改。六个SNS suite覆盖三后端及十条查询签名、两种安装／关闭顺序各20轮、宿主一次、异常身份、额度拒绝、安装回滚及卸载失败计费重试。另运行置顶分组完整安装器及SQL检查、宿主启动恢复与运行状态、项目配置和规范回归。没有把这些替身结果描述为全部功能真实微信同开通过。

## 最终验证与历史失败

最终 [validation.json](validation.json) 中六组命令全部退出0：

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| 完整生产SDK/API102编译＋六SNS suite | `python3 -u scripts/check_sns_recall.py` | 0 |
| 宿主启动、等待、五次上限与回滚 | `python3 -u scripts/check_host_database_startup.py` | 0 |
| 运行状态、重试及状态顺序 | `python3 -u scripts/check_host_runtime_status.py` | 0 |
| 项目规范、core、配置备份及关联检查 | `python3 -u scripts/check_project.py` | 0 |
| 完整置顶分组及既有直接消费者 | `python3 -u scripts/check_pinned_groups.py` | 0 |
| 置顶SQL关联 | `python3 -u scripts/check_pinned_group_sql.py` | 0 |

六个SNS suite为Install、Sharing、Refresh、Replacement、Improve、Startup。新增启动专项使用真实安装器／Registry／RuntimeServices／HostRecoverySignals，覆盖20轮动态单开／同开冷启动、无需Activity或配置通知的定时恢复、自定义文字经过正文CAS及独立Improve模型显示、就绪与取存储间竞态、真实错误原对象保留、评论单开、等待中关闭及最终无Hook／Handler残留。宿主检查覆盖五个到达点、重试耗尽、清理失败与迟到回调等边界。

Android、微信账号／数据库／网络／protobuf传输及MVVM消费仍是显式JVM替身。完整SDK编译没有替换生产类；运行期替身不能验证ART、实际服务器或像素刷新。编译中的既有弃用／Kotlin警告保留在日志，没有改动无关代码以清理警告。

[基准复核](baseline-recheck.json)从 `git show 555539e...:SnsAntiRecallFeature.java` 重新编译真实旧安装器，其他生产依赖来自最终完整SDK产物，当前相同回归分别得到冷启动及存储边界竞态的 `FAILED / b41.c` 预期失败。该对照仅更换真实旧安装器，不是旧全项目重新构建。新安装器通过同一断言。

历史文件含义：

- `baseline.log`、`baseline-race.log`是早期专项失败；`baseline-initial-job.json`是更早整套任务的退出1元数据，其原始整套输出已被之前的专项覆盖，**不能配对解释**。可靠可复核对照以 `baseline-recheck*.log/.json` 为准。
- `iteration-first-full.log/.json`记录首轮新实现误用仅允许实例方法的 `exact` 校验助手，导致静态就绪方法校验失败；`iteration-static-descriptor.log/.json`保留同次失败副本。现实现使用单独static校验，最终通过。
- 初版竞态注入只会被新实现调用，不能有效复现旧版失败；现改为新旧都会到达的 `p4.beforeGet` 存储边界，正式对照与最终suite均使用后者。
- 继续工作时一次前台基准复核被工具10秒超时中断，不计结果；随后后台完整复核已得到退出码和精确失败断言。命令工具顶层退出0不作为子命令成功凭据。

最终整批检查期间1074个非Markdown、非docs输入SHA256一致，见 [input-sha256.json](input-sha256.json)。之后仅修改 `SnsDetailChecks`的一行注释；重新定向编译的两个class与最终测试产物逐字节一致，记录在 [comment-verification.json](comment-verification.json)。交付输入见 [delivery-input-sha256.json](delivery-input-sha256.json)，提交前及提交树再核对。

## 交付与待验收

固定清单：①原生核查、②修复和回归、③最终允许检查已完成，**3/4**；④文档／版本／统一中文提交推送，以包含本记录的提交、本地HEAD与联网 `origin/dev` 同哈希、干净工作区和提交树输入核对为闭环条件，满足后源码交付 **4/4**。

本版动态实机 **0/1**。真实好友删除回包、更新后冷启动、ART／UI刷新以及至少60分钟同条件CPU／帧耗时／GC／内存仍待用户实机验收；不能承诺本次反馈已最终解决或零性能回退。账号就绪检查修复的是已证实的安装阻断，不能保证没有删除信号时凭缓存推断删除。

本轮未运行Gradle、未构建APK／Android/R8、未操作用户手机、未追踪CI或下载构建产物；pl仓库仅作参考，未修改。源码交付与实机验收分别登记。
