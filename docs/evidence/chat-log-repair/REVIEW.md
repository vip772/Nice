# 启动日志两项修复

基线：`dev` / `1f5423e41d1a69542adee4ad816dbac6456c34a4`（1.0.81）。新版：1.0.82（91）。只改日志涉及的两条路径，不修改设置、业务开关或 pl。

## 根因与修复

- `remove_restrictions / ModificationTargetConflict`：微信 3180 的 `RevokeNativeMsgEvent` 和 `VoipCheckIsDeviceUsingEvent` 都继承 `com.tencent.mm.sdk.event.IEvent.e():boolean`，该方法为 final 实例方法。无视撤回的「保留自己撤回」先取得修改权时，移除通话媒体限制再注册成功后观察会冲突，进而回滚「移除拦截」本组。原夹具把撤回事件的 `e()` 误声明在子类，无法重现。修正夹具后旧版同用例复现冲突。
- 仅为该签名登记一个共享物理目标：`anti_recall` 允许修改，`remove_restrictions` 允许成功后观察。顺序固定为撤回拦截在外，VoIP 观察在内；撤回短路不执行宿主或观察，其他事件执行宿主一次，保留原返回值与异常。两个订阅各自计费，最后一个所有者退出才卸载物理 Hook；不开放其它目标或所有者。VoIP 仍只在既有语音作用域内修改布尔字段。
- `message_forward / c`：官方群发安装调用 `dm3.k0.cj():dm3.z`，原生方法经 `gp0.j1.b().c()` 校验账号，尚未就绪会抛 `b41.c`；转发反射层透传此类型。仅把该取值处的确切原生类型转换成 `HostNotReadyException`，并把同一次原生读取移到转发磁盘、监听和 Hook 分配之前。现有 `WAITING` 及有限重试会在账号就绪后安装；其他错误仍报告 `FAILED`，不掩盖。

宿主依据：3180 APK SHA256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`；事件继承见 classes8.dex（`3cac020aa6023c113acc6c0b8d6b916e1b2773534696228d7b9a9a9a657d74f4`）；群发存储见 classes11.dex（`25e427d13ba8917bf1a523f1289fbc9f6f0ecf77b470306eace2c36926ebd7e8`）。原生账号异常的既有核验见[朋友圈启动修复](../sns-anti-recall/startup-repair/REVIEW.md)。现场日志不含完整栈；根因由源码、原生方法体与旧版对照共同确认。

## 本地验证

以下均使用 Java 17。

- `python3 scripts/check_project.py`：退出 0，核心配置、资源和生命周期检查通过。
- `NICE_CHAT_WORK=/tmp/nice-log-repair-check python3 scripts/check_chat_utilities.py`：退出 0，真实安装器与管理器、明确的 Android/微信替身。新增两个消费者双顺序启停及 80 轮重开、事件作用域/返回/异常/原生次数校验。N转发冷启动进入等待且不留下转发资源；原有恢复信号触发控制线程重新安装，其他功能不重装，异常类型不可误判。旧版相同夹具分别退出 1，复现 `ModificationTargetConflict` 与 `b41.c`。
- `NICE_FORWARD_WORK=/tmp/nice-log-repair-forward python3 scripts/check_forward.py`：退出 0，转发相关九功能 115 物理目标、80 轮组合重开及既有直接消费者回归通过。
- `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py`：退出 0，完整 SDK/API102 编译、原防撤回与共享生命周期回归通过。
- `git diff --check`：通过。

未运行 Gradle、未构建 APK、未操作手机、不跟踪 CI。新版微信冷启动、两开关实机同开与长期性能待验收。
