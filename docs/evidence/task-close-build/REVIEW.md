# Nice 1.0.70（79）任务关闭竞态与构建前检查修复

基准：`dev` / `713e37680ad8fbab1d21a3e95aecd25329569172`，起始工作区干净。用户上传构建日志 `logs_118788856574.zip` 并反馈构建错误。分析使用该归档，不轮询Actions、不读取签名或用户配置、不运行Gradle／APK、不操作手机，pl只读。

## 已确认的失败位置

归档checkout对应713e376，Java为Temurin17.0.21+9／x64。`verify` 的 `Architecture and lifecycle checks` 执行 `python3 scripts/check_project.py`，在 `FrameworkChecks.java:119` 抛AssertionError并退出1；后续Gradle／Lint／R8／APK步骤未执行。最小失败栈与归档摘要见[ci-failure.json](ci-failure.json)，完整用户归档不提交Git。

该行检查关闭任务所有者后：运行任务已取消、排队任务已取消，且至多保留一个仍在退出的运行任务。不能通过删除断言、放宽isCancelled或重跑碰运气修复。

## 根因与实现

`TaskOwner.close()` 在所有者锁内设置closed并取得HashSet任务快照，再在锁外逐项取消。若先取消合作运行任务，该任务可能很快响应中断并退出，worker随即取得下一个排队任务；此时close尚未遍历到它。旧 `OwnedTask.run()` 只判断该Future是否已经取消，没有检查所有者closed，于是该任务可执行。测试中的排队任务抛错并完成后，后到的cancel无法再把它改为取消状态，`queued.isCancelled()`为false，符合上传日志中的失败断言。

生产修复只在 `OwnedTask.run()` 现有锁内的执行权准入中增加closed校验：

- 所有者关闭或Future已取消时，不取得运行权；在锁外取消Future，业务体不执行。
- 准入和closed发布使用同一个所有者锁，关闭之后不允许尚未准入的任务执行。
- cancel在锁外完成，避免done／executor.remove形成调度重入时持有所有者锁。
- 已准入任务仍标记running，close只请求取消／中断；外层run-finally实际完成后才释放计费。不合作任务不会因Future已取消而提前清零，SharedTasks同ID重开门禁保持。
- 正常已完成Future不可再取消是合法行为；不把“所有历史Future在close后都必须cancelled”作为通用要求。原测试的场景是明确尚未启动的排队任务，约束应继续保留。

原复合断言拆成三条具名错误，要求未放宽。没有变更Hook、配置、数据库等待语义、功能开关或资源预算，也没有新增线程、队列和持续轮询。

## 确定性对照与回归

新增 `TaskOwnerChecks` 已接入原 `check_project.py` 的CI必跑列表；独立入口 `check_task_owner.py` 可读取固定旧提交源码，无需checkout或改生产文件。

同一测试中用受控ThreadPoolExecutor固定“第一个取消触发移除、移除时立即交接另一个尚未取消任务”的顺序，不依赖HashSet顺序或sleep。旧713e376成功编译后立即失败，错误为 `close must block a dequeued task before cancelling its snapshot entry`；修复版1000轮通过，断言业务执行次数0、两个未准入Future均取消、任务额度与队列无残留。[before.log](before.log)和[task.log](task.log)保留实际输出。

其余使用真实Java线程／闩锁验证：

- beforeExecute暂停：任务已出队但未进入OwnedTask.run，关闭后真正取消，放行后不执行业务体。
- 不合作任务收到中断仍未退出：Future已取消但size保持1，同ID不能重开；独立所有者任务与队列保留，真实退出后才能重开。
- Future已完成但错误报告仍在执行：保留原异常身份，size不会随get／isDone提前清零，报告完成后由finally归还。
- 任务自行close不会等待自己、不会死锁；排队业务不执行，运行任务退出后清零。
- executor准入拒绝明确抛错，预留的任务所有权释放。

[validation.json](validation.json)记录冻结输入后的命令、退出码和耗时。旧版返回1是预期负向对照，其他检查须为0；不计为“旧版检查通过”。[input-sha256.json](input-sha256.json)用于核对验证期间及最终提交输入。

公共任务管理器直接用于FeatureContext／SharedTasks和各功能worker，所以回归核心资源与代际、数据库启动恢复、实际置顶分组安装器及其共享管理器／旧直接消费者、沉浸图片worker取消与冷首聊／后台恢复。生产SDK36／官方API102与完整Compose另行定向编译。Hook目标、顺序及白名单未修改，不做无依据的全功能排列组合。

## 交付与边界

版本1.0.70（79）。①日志定位②生产修复③允许本地验证，以最终记录完成3/4；④统一中文提交、实际origin/dev同哈希、工作区干净及输入核对后源码交付4/4。Git哈希以实际提交查询为准。

上传日志证明旧版CI失败，不证明新版CI成功。任务/core检查执行真实Java并发；实际运行时消费者的Android／微信声明和native Hook仍是显式JVM边界，原DEX本轮未重核。未运行Gradle／APK／Lint／R8、未操作手机、未追踪新版CI。Android实机启停、ART以及长期性能待验收。
