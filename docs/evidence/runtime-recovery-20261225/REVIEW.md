# 运行中配置通信中断后的恢复

基线 `3c0daf64`，适用现行主进程及受支持子进程，不改变 3180 / 3220 或未知档案的准入。

## 故障链与边界

- 日志中有 `OfflineLicenseClient.read` 调用异常、配置授权请求和状态报告失败。已启动的 `HostRuntime.refresh()` 读取失败后关闭业务并清除授权期限，原来的配置退避只等待首次连接，因而可能没有下一次主动读取。状态报告失败不是这一关闭动作。现有证据不能区分设备上首次 IPC 中断的原因。
- 主、子进程读取失败时仍停止业务，不使用缓存授权。复用 `HostRecoverySignals` 的 250、500、1000、2000、4000 ms 退避；用完后没有常驻轮询，前台恢复或真实配置通知可再触发读取。明确拒绝授权不按通信错误重试。只有重新验证授权和配置后才能安装业务。
- 主进程将刷新及前台检查合并到同一个控制槽，真实刷新优先。单独补报状态不会重读授权和配置；恢复时补齐宿主信息，不伪造第二次加载。读取、解码、应用和报告分开诊断，不记录异常正文。
- 预算前后相同：主进程普通控制槽 8、子进程 2，各自保留键最多 2 个；主进程使用 refresh / diagnostic，子进程使用 refresh / grant。单进程同一时间最多一个依赖重试回调，沿用原有授权到期机制。未增加功能 Hook、线程、常驻服务或缓存，未扩大资源上限。

## 本地验证

基线用 `python3 -B scripts/check_host_database_startup.py --source-ref 3c0daf64 --suite configuration` 分别先运行两个新场景，均以断言失败（1）复现：运行中断连后未主动恢复、仅补报状态却重新读取配置。准备夹具期间另有缺少 RecallBadge 替身和变量重名两次编译失败，均已更正，不计为复现证据。

最终工作树以下命令均返回 0。`SDK` 指本轮新建的生产编译输出。

| 命令 | 覆盖 |
|---|---|
| `NICE_SDK_OUTPUT="$SDK" python3 -B scripts/check_payment_page_sdk.py` | SDK/API102/Compose，1163 个生产输入前后一致，无重复类 |
| `python3 -B scripts/check_dpi.py --sdk-classes "$SDK"` | 子进程 20 轮授权读取异常与快照不可用交替、恢复时拒绝授权、到期及清理 |
| `python3 -B scripts/check_host_database_startup.py` | 主进程启动后中断、快照失败耗尽五次退避、停止轮询、前台恢复、元数据和数据库等待窗口交接 |
| `python3 -B scripts/check_host_runtime_status.py` | 状态单独补报、普通队列已满时的刷新合并、入口独立性 |
| `python3 -B scripts/check_host_recovery_signals.py` | 节流、迟到回调、关闭与失败代际 |
| `python3 -B scripts/check_config_connection.py` | 读取授权传输、一次性回执和拒绝路径 |
| `python3 -B scripts/check_control_errors.py` | 控制队列容量、保留槽、重入和异常隔离 |
| `python3 -B scripts/check_project.py` | 项目守卫、授权门控、功能与资源声明检查 |

## 待实机验收

SDK 编译及 JVM 替身不能替代 Android/R8、ART、Binder 或设备长期运行。未运行 Gradle、构建 APK 或操作微信。原故障设备更新后，在原有配置下正常使用并切换前后台，核对原有功能实际效果与 Nice 状态。若再次中断，先观察能否自行恢复，再切回前台，记录异常与恢复时间及脱敏错误阶段。仍需同条件长期观察内存、流畅度和重复触发情况。
