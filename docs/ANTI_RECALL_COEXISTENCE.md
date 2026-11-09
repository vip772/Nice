# 防撤回与艾特扩展共存修复（1.0.8 / 17）

起点 8c2c844。用户确认1.0.7收信恢复，随后报告防撤回完全失效。1.0.7 CI 42565487176 已核实 completed/success，但不能据此证明功能安装成功。

## 证据与修复

1. FeatureUi.open 原来以 context.modify 独占 Activity.onResume。艾特扩展与防撤回标记都调用它，RuntimeServices.modify 对重复目标抛 RejectedExecutionException。防撤回在安装标记后才安装核心撤回入口，因此此处冲突使整代安装回滚。这是可重现的代码缺陷；设备状态也记录了 feature.lifecycle: RejectedExecutionException，但现有脱敏日志不包含具体功能及阶段，不能把每条记录都归于此处。
2. 改为 FeatureUi.observeResumes → context.after，共享一个物理 Hook，各功能独立订阅。保留原生成功后回调、Activity/Application筛选和弱引用，关闭订阅不影响其他功能。
3. 原防撤回资源上限24没有覆盖全部子功能。记录缓存和自身3、UI2、徽标1、绑定1、提示缓存1、提示scope2、任务owner1，合计11；自己撤回保护有11个固定Hook，再加两种数据库的update/updateWithOnConflict，基础匹配共4个；核心入口1，合计27。数据库厂商实现的匹配方法数可能不同，运行时仍受32个资源及32个平台句柄约束，超过仍拒绝并回滚。功能定义调整至32，未扩大队列或线程。测试对两种数据库均暴露update和updateWithOnConflict，避免继续漏测。

## 验证

- 生产 FeatureUi.observeResumes 注册路径：两个功能所有者、原生调用一次、两种关闭顺序、20次启停。
- 保留旧独占实现，新回归明确失败：Modification target busy，见 evidence/resume-before.txt。
- 完整预算核算占位加实际自己撤回安装器测试：仅将资源上限恢复24明确失败 Resource ownership rejected，见 evidence/recall-budget-before.txt。该测试是预算边界验证，不是完整Android UI安装或性能验证。
- 修复后SDK/API102定向编译及现有撤回、自己撤回、记录、提示、作用域与公共调用回归通过，见 evidence/resume-after.txt。
- 项目静态/纯Java检查另见 evidence/resume-project.txt。未运行Gradle，未本地构建APK。

## 剩余边界

新版CI和实机需分别核实。双功能同时开启后的真实安装、私聊/群聊撤回、媒体自己撤回保留、冷启动与反复开关、普通收发、至少60分钟性能仍待新版实机验收。optional提示/标记初始化的其他异常仍按当前事务策略回滚，未实现可选能力独立降级；本次不宣称所有初始化失败场景均已解决。源码与定向回归完成不等于用户报告的故障已经实机闭环。
