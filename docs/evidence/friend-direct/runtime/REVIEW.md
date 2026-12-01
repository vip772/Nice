# 好友直达运行时交付与回归

本记录只覆盖本代理负责的好友直达运行时、统计弱交互桥和定向夹具，不代替主代理的设置/路由/总预算、左滑引用、标题修复及最终整合审查。基线 HEAD 为 `d8b8def94397cf693d521b52c7bcaff3864f949b`；共享工作树并非干净工作树。本代理未暂存、提交、推送、改版本、运行 Gradle/APK、操作手机或跟踪 CI。

## 当前结果与复现

[最终运行回执](passed/result.json)全部五阶段退出 0，[158 项输入清单](passed/inputs.json)与测试前后源码一致，`changed_inputs=[]`；[行为输出](passed/runtime.log)为 **11,355 项断言、240 轮真实安装器共存**。运行时重新编译当前 core 与相关 Java/Kotlin 生产，Android/3180/API102 边界使用显式替身，没有替换 `com.nice` 生产实现。

```sh
python3 scripts/check_friend_direct_runtime.py \
  --sdk /tmp/nice-friend-direct-136-sdk \
  --work /tmp/nice-friend-direct-runtime-136-after-cleanup
```

[关联群统计回执](passed/statistics-result.json)同样退出 0；[其行为输出](passed/statistics-runtime.log)为 20,685 项断言、240 轮统计/标题/输入框真实安装器共存和 29 处安装失败回滚。两个结果均只是各自输入快照，后续标题生产修改和完整 SDK/API102/Compose 编译由主代理重新统一验证。

[命令及旧路径结果](commands.json)记录了旧路径辅助脚本退出 0、三个业务用例分别退出 1 的区别，不能用辅助脚本的退出码把旧路径记为通过。最终全量脚本自身执行、各阶段及输入漂移检查均通过。

## 已交付行为和资源所有权

- 独立默认关闭的 `friend_direct` 安装器；不安装新物理 Hook，不替换宿主 listener/TouchDelegate。统计只发布模块 label/layout/绘制 host/room 的弱来源；好友直达在当前 resumed decor 添加一个透明子 View，矩形严格跟随统计文字。关闭好友直达只撤自己的载体、观察者、生命周期回调和弹窗，统计保留。
- 单一 [命中实现](../../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectHitTarget.kt)处理指针身份、径向系统 slop、移出、多指、CANCEL/OUTSIDE；矩形外 DOWN 不消费。没有第二份 ClickGateView。
- 居中 Nice 原生 Dialog/ListView；常规最多显示五行，滚动回收。32 项/页、保留 3 页；8 张最多 96×96 ARGB 头像。空/缩页、失败页、回滚后重新取已淘汰成功头像有明确行为；SQL 不可用不显示为已核实的零好友。
- 同一受管理 worker 槽串行完成首次查询、分页、头像 URL/HTTP/解码。头像传输≤1 MiB，不跟重定向，连接/读取 2 秒超时、读取循环 3 秒期限，原图尺寸≤8192，采样结果≤96×96。真实 native 阻塞仍只能等待实际退出，不宣称硬性墙钟中断。
- [Store](../../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectStore.java)独立 DIRECTORY 租约；静态 `gp0.j1.a()`、`b41.y1.u()`、`gp0.j1.x()`，存储实例字段 `f`，数据库实例 `B(String,String[]):Cursor`。沿用项目已登记的 3180 合同，本轮未重新反编译或运行 ART。
- 群/账号/Activity/ticket 在读取和消费端隔离，私聊导航采用 `ChattingUI` 的 `Chat_User` 与 `finish_direct=true`。无可用当前身份时退役本代并请求统一恢复；不把主线程派发成功当作 UI 已删除。
- UI/native 写入、dismiss、remove 失败继续持有 owner 和两条 cache claim；一个 `incoming` bitmap 保存部分写入责任，不能为了通过夹具提前 recycle。

预算建议与当前登记为 `FeatureBudget(0,2,2,0,1,2,17MiB,1,0,0)`、资源槽 4；16 MiB 串行查询/传输/解码 scratch 与 1 MiB 有界 UI，两个固定 claim。业务和清理各一个主队列 callback 槽；不额外申请第二个 worker 槽。没有借用统计预算或在本代理放大全局限制。最终全局申报与准入决定归主代理，计算及查询合同见[独立资源审查](../resource-review.md)。这些是准入声明，不是实测 RAM 或 native SQLite 精确峰值。

## 本轮具体缺陷与修复

1. **双窗口**：[旧生产失败](before/before-multiwindow.log)。两个窗口的统计均可见，B 后 publish 时，回到 A 会先选 B 再因 root 不符撤 A 的入口。现在 [current(root)](../../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingStatisticsInteraction.kt#L37)先按 resumed decor 筛选，再选该窗口的最新来源；同 label 不重复 publish 也能恢复入口。
2. **取消头像请求**：[旧生产失败](before/before-avatar.log)。排队头像离屏取消和已解码结果到达时无目标，原先保留 attempted 导致回滚后永久占位。现在只在这些取消/离屏丢弃路径清 attempted；真正返回 null 的失败仍抑制自动重试，成功缓存淘汰也可重新请求。
3. **重复清理**：[旧完整用例失败](before/before-all.log)。UI 已清理后重复 close 继续投递同一个清理回调，使恢复链不能稳定归零。现在 `uiCleaned` 后不再投递。
4. **实际退出**：`Work.finished()`现在只采用 TaskOwner afterExit 写入的 exited；Future 的 cancel/isDone 不视为 worker 退出。非合作查询继续占账，新代不能提前运行；退出后迟到结果不能挂到新群或账号。
5. **关闭异常遗漏**：[修复前运行失败](before/cleanup-reporting.log)。失活 FeatureContext 的 report 会忽略异步清理错误。现在只保存一个异常，下一次 close 先推进清理，再经现有控制器抛出上次异常；没有新增框架、调度或状态队列，也没有用抛错阻断本次清理进展。

## 测试覆盖和夹具修正

[真实运行夹具](../../../../scripts/fixtures/friend-direct/FriendDirectRuntimeChecks.java)覆盖：默认关/独立开启/精确命中；20 轮触摸；好友/统计两个安装器双向开启、双向关闭各20轮（80轮）；好友/统计/真实 INTEGRATED 或 SEPARATED 标题同样各20轮（160轮），并检验位移后命中和关闭一方保留其他消费者。另有拒绝准入、分页/图像上限、非合作 worker、空值语义、部分原生注册、迟到回调、换群/换账号/pause、native dismiss/remove/图像写入失败和重试。

测试过程中纠正的平台替身缺项包括 OnShowListener、Dialog 构造、DisplayMetrics 高度、WindowManager 和重复 setSingleLine。它们是夹具编译/平台缺陷，不能归为产品缺陷。后续两次失败也分别属于夹具控制时序：[未应用控制器恢复请求](fixture-corrections/missing-control-refresh.log)、[新代 bootstrap 尚未执行就点击](fixture-corrections/bootstrap-not-drained.log)。现夹具等待真实刷新请求后再应用配置，等待本代实际命中载体出现后才点击，没有放宽“worker 未退出不可恢复”或生产所有权断言。

头像写入失败注入固定针对 friend0，并接受 bitmap 仍由 incoming 或缓存保有；没有要求生产通过错误提前释放来满足测试。最终脚本使用新的工作目录和当前生产，不以旧增量 runner 作为最终结果。

## 留待主代理与实机验收

本次通过后的运行时生产不再改动，交付输入和产物仍保存在命令所示临时目录；本目录保留结果、输入哈希与文本日志。主代理须在标题修改稳定后重新核对当前输入并统一执行最终完整 SDK/API102/Compose 与相关检查。

真实 Android 窗口触摸/滚动/私聊跳转、五行高度和大小字体/横竖屏/亮暗色像素、网络真实解码、ART/R8、真实数据库性能和至少60分钟同条件性能尚未验收；本地替身通过不能转记为设备验收。附件截图未提供可读路径，本代理没有读取或推断其像素内容。
