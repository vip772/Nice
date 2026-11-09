# 1.0.7 收信回归排查与 API102 调用修复

用户报告 1.0.6 安装后微信只能发送、无法接收。该报告作为未闭环的严重实机回归处理；1.0.6 的 CI 成功不代表收信验收通过。

## 已确认的代码错误

RuntimeServices.modify 的 Invocation.proceed 无条件调用 chain.proceedWith(receiver,args)。官方 API102 102.0.0 文档规定静态方法拦截器不能调用 proceedWith，应使用保留原 receiver 的 proceed(args)。本轮系统消息时间适配对 b41.aa.n(String,long) 静态方法安装共享 Hook；静态调用在没有覆盖作用域时同样需要安全执行原生方法。自己撤回保护也涉及静态方法。

修复：receiver 未变化时使用 chain.proceed(args)，仅显式更换实例 receiver 时使用 proceedWith。保留原生异常传播、调用一次和模块前后异常处理逻辑。没有扩大撤回拦截范围。

官方证据：https://github.com/libxposed/api/blob/102.0.0/api/src/main/java/io/github/libxposed/api/XposedInterface.java （Chain.proceed/proceedWith 文档）。

## 原验证漏洞与前后对照

原测试替身将 proceed/proceedWith 等同处理，未执行静态方法禁止更换 receiver 的约束，导致无效实现通过。现在两种替身入口均拒绝静态 proceedWith；使用旧 RuntimeServices 执行新测试会在 SelfRecallProtection 的静态原生清理放行中抛 IllegalArgumentException，使用修复实现通过。原生系统提示替身包含 b41.aa.n 的静态时间方法、作用域外放行、双功能与异常恢复检查。

本地项目检查、SDK36/官方 API102 定向编译及现有行为回归通过，未运行本地 Gradle，未构建本地 APK。证据见 evidence/api102-static-before.txt 与 api102-static-after.txt。

## 实机证据边界

只读检查了 Nice 版本、配置布尔开关、加载状态、微信 logcat 和线程转储。采样时保存配置 anti_recall.enabled=false，mention_extension.enabled=true，提醒开启，日志开关关闭；这不证明故障发生时配置相同。采样未取得收信失败的直接异常栈，不能据此认定 API 错误是全部故障的唯一根因。设备包含不同 Android 用户的两个微信进程，取样按用户0区分；不把其他用户模块日志归因到 Nice。

未修改设备配置、未清空聊天数据、未发送消息。修复版仍需验证普通私聊/群聊文字和媒体接收、单开/双开、提示与撤回、关闭重开和冷启动；至少60分钟性能验收未完成。当前收信故障状态：代码缺陷已修复，故障根因关联与收信恢复待实机确认。不得宣布整体完成。

用户后续实机确认1.0.7已恢复收信；随后报告防撤回失效，独立跟踪于 ANTI_RECALL_COEXISTENCE.md。1.0.7 CI 42565487176 已确认 success。
