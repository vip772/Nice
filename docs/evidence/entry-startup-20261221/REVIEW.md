# 启动通信与微信设置入口兼容修复复核

日期：2026-12-21
基线：`main` / `d5523bb0addfa4a469bfac18bab8c3a57c3fea9c`
范围：Nice 宿主启动、固定配置 URI 授权、常规微信设置入口、Nice Activity 配置重连与运行状态展示。首页加号快捷入口仍与常规设置入口分离。

## 已完成的源码改造

- `HostRuntime` 在配置授权前先安装常规原生微信设置入口；配置恢复刷新时仍会补偿检查入口状态。
- 原先“一次失败后永久不再重试”的状态改为明确的 `ready / failed / retired` 语义。成功完整回滚的失败安装可重试；清理未完成的资源仍计费并阻止重复建代。
- 设置入口子作用域通过宿主资源租约管理，关闭顺序为先停桥接与传输、再释放子 scope；宿主身份变化后永久退休，未知/不支持档案不安装。
- 固定微信配置 URI、`com.tencent.mm` 目标、只读授权和 Provider UID 校验未放宽。授权在途只允许一个广播，最多合并一个等待回执；关闭、队列拒绝、广播迟到和死亡 Activity 均以失败回执收口，不能重新打开已关闭 runtime。
- `MainActivity` 先挂载宿主 receiver 再发起授权；回执必须匹配当前 HostSession 与 receiver 代次，旧 Activity/旧授权回执不能刷新新会话。
- `SettingsModel` 增加可见的连接失败提示和单次重试动作；失败不清除已有配置，成功回执才刷新配置。
- `RuntimeDiagnostics` 与日志页显示当前 `settingsEntry` 状态；现有日志清空/导出仍走实际 Provider 数据。

## 验证记录

以下命令均针对当前工作树；未运行 Gradle，未构建 APK。

| 命令 | 返回码 | 结果 |
|---|---:|---|
| `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_host_database_startup.py --suite configuration` | 0 | 40 轮冷授权/配置恢复、80 轮 8.0.80 设置重连；覆盖入口先于授权、授权在途合并回执、关闭后迟到回调、Provider/恢复边界 |
| `python3 scripts/check_host_runtime_status.py` | 0 | 真实 `HostRuntime` + registry/diagnostics 显式替身检查通过 |
| `python3 scripts/check_config_connection.py` | 0 | 固定 UID/URI、两种广播回执路径、拒绝与发送失败检查通过 |
| `python3 scripts/check_host_recovery_signals.py` | 0 | 恢复信号、迟到回调、注销重试与 700 轮生命周期检查通过 |
| `python3 scripts/check_settings_entry_late.py` | 0 | 5097 项设置入口检查通过；含双档案、20 次重开、失败安装、容量、失败 unhook 重试及构造竞态 |
| `python3 scripts/check_host_session.py` | 0 | HostSession 缺失/死亡/重启 token、20 次死亡循环、旧回调隔离、任务根与子 Activity 清理通过 |
| `python3 scripts/check_feature_bindings.py` | 0 | RuntimeFeatures 定义/安装器一一对应及缺失/多余绑定拒绝通过 |
| `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_project.py` | 0 | 项目级 JDK17 检查通过，含项目、配置、生命周期、入口可见性、共享与宿主专项 |
| `NICE_SDK_OUTPUT=/tmp/nice-config-entry-sdk-final python3 scripts/check_payment_page_sdk.py` | 0 | 当前工作树全量 app/runtime/core/script-engine SDK/API102/Compose 定向编译通过；1130 个生产输入，`changed_inputs=[]` |
| `git diff --check` | 0 | 差异格式检查通过 |

曾有一次 `check_project.py` 使用系统 JDK21 运行时因现有 `check_entry_visibility.py` 显式替身的 `-Werror [this-escape]` 报警退出；未修改生产代码或放宽检查，按仓库既有 JDK17 约定使用 `java-17-openjdk-arm64` 重跑后通过。该失败记录保留，不隐去。

## 资源与兼容边界

- 设置入口 scope 仍为 7 个槽，宿主主 runtime scope 仍为 9 个槽；本轮没有扩大预算。入口子 scope 只增加一个受管宿主 lease，失败清理未完成时继续计费。
- 已核实档案仍为 `V8078_3180` 与 `V8080_3220`；未知或缺失 SETTINGS_ENTRY 能力继续拒绝。
- 资源数值是准入/生命周期申报，不是进程 RAM、GC 或帧耗时实测。

## 尚未完成／待验收

- 未运行 Android/R8/Gradle 构建，未在微信 ART/Binder/真实 ROM、主微信或分身微信上验收；不能据此宣称所有设备入口均已修好。
- 未测量首屏时延、长期内存、GC、帧耗时或分身 scope 加载情况。
- 仍需用户安装 CI/构建产物并在两部设备的主微信与分身微信分别确认入口、打开 Nice、配置同步、连接失败重试和宿主重启后的行为。
