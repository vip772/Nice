# 引用问小薇

本功能面向已核实的微信 8.0.80／3220，独立默认关闭。8.0.78／3180 不提供此能力，也不安装本功能 Hook；原有引用、艾特扩展等功能保留。

首次接入见[实现与验证记录](evidence/quote-xiaowei-20261216/REVIEW.md)。本次图片读取和入口修复见[复核记录](#图片读取与入口复核)。真实服务端改图、ART、Binder、绘制与手动发送尚未实机验收。Nice 版本保持 1.0.139／148。

## 使用

1. 在 Nice「功能 → 黑科技 → 引用问小薇」开启开关。搜索「引用问小微」也能找到同一开关。
2. 在微信原会话引用他人发送的一张图片，输入 `#小薇 修改要求` 并发送。例如：`#小薇 把背景改成浅蓝色，保留人物`。
3. 聊天中发送的引用文字为“小薇”。完整修改要求用于本次助手请求，Nice 弹窗显示来源图片、进度和真实结果。
4. 得到结果后左右拖动分界线：左拖显示更多改后，右拖显示更多改前。
5. 确认后点击一次「发送」，结果交给触发时固定的账号和原会话。关闭弹窗不会触发发送。

每个功能代次只保留一项操作。图片处理中最多等待 5 分钟；超时会结束弹窗等待并提示，不自动重发。窗口失效、账号变化或已有操作时也不会重发要求。发送请求一旦进入微信，返回值、异常或超时均不能代替原生 Finish；结果未确认时查看原聊天，不自动重试。

## 图片与结果身份

来源在后台按 server ID 重读消息，并核对 local ID、会话、图片类型、他人消息、撤回标志、账号和数据库身份。优先复制微信已完成的本地图片；只有媒体存储有效且本地选择器明确返回空时，才使用同条消息的 CDN 描述下载。空路径、不可读文件或失效存储不会被当成成功来源。

本地最佳缓存可能是压缩大图，服务端处理的 big 图片与预览分辨率可能不同。界面显示实际来源和生成结果，未实现伪造的“已改图”预览。

本地缓存、下载的引用原图和改图结果都优先读取微信提供的图片流。普通图片按原字节复制。识别到 `wxgf` 文件头时，先由微信读取图片尺寸，再用微信的转换服务生成兼容副本。转换只写入本次操作的临时文件，不改微信缓存，也不更换改图请求中的原图片标识。

单图最多 16 MiB，单边最多 16,384 像素，总像素最多 32,000,000。遇到格式无法识别或微信转换失败，可在微信中查看原图后重新引用。若提示文件或尺寸超限，请换一张较小的图片。失败后不会自动重试。

请求使用一项专属 business/reuse 身份和一次原生 round。轮次 ID 与完整 instance key 各自读取的 session ID 必须相等；其他会话回执不会决定本次身份。早期报告只暂存有界标量，验证身份后才接收对应 query 和 trace。

结果只读助手数据库中 `dialogueId + traceMsgid + direction=0 + type=1` 的记录，再核对图片卡内 query ID 与数据库行 server ID。下载真实成功、复制为 Nice 自有文件并验图后才进入可发送状态。图片 READY 与原生会话退出分别判断。

## 生命周期与资源

功能通过 FeatureContext 管理，关闭后停止业务并保留退出所需回执。专属 Launch A/B/C 只拦截自己的完整 key；其他调用透传。Nice 内容实际绘制且窗口 resumed 后才报告展示，不用 Activity 创建或 CONNECT 冒充已显示。

原生启动返回可能早于会话创建，关闭时不能先取消未绑定轮次再把一次销毁回执误当全部退出。身份检查由真实事件触发，并用固定次数的单 key 延迟检查跨越 A3 早于 Bind 的间隙；不重新发送业务请求。无法确认的原生尾部仍占用原代次和预算。

报告观察器的解绑入同一服务队列，随后由只读 typed 回调确认队列顺序，再把唯一的宿主析构对象交回宿主。会话销毁还需专属 C 和存活检查；这些条件没有满足前不释放份额、不并开新代次。

宿主准入声明如下。这是额度声明，不是实测 RAM 峰值。

| 项目 | 声明与归属 |
| --- | --- |
| 独占 Hook 峰值 | 6：5 个常驻及 1 个临时生命周期捕获 |
| 共享引用入口 | 1 个订阅，复用与艾特扩展的专用物理目标 |
| handles／owned／scope | 11／4／14；Runtime、目录租约、Bridge、Session 四个 owner |
| 工作任务 | 4 个共享任务槽，包含排队、运行和真实退出前尾部 |
| 状态缓存 | 2 项，共 6,029,312 B（5.75 MiB）：Runtime 256 KiB、Bridge 5.5 MiB |
| 目录能力 | 1 项 DIRECTORY，无 DEX 租约 |
| 磁盘 | 原图、结果各一份自有文件，各预留 16 MiB。微信转换接口没有写入上限参数，转换期间可能短时超额。返回后拒绝超限输出并尝试立即删除 |
| Nice 预览 | 独立单窗口 owner、1 个 decoder 与 1 个排队任务、最多 2 个只读 PFD |
| 预览像素 | 每图最多 2 MP／8 MiB，两图合计最多 16 MiB；不把编码图整体读入 RAM |

清理失败、未完成的原生下载、发送读图或已进入的 worker 都继续计费。发送器未确认结束时，Bridge 即使被 ResourceScope 独立关闭也不能提前删除结果文件。来源和结果只属于本次操作，不进入设置、备份或诊断。

统一配置只增加 `quote_xiaowei.enabled`，默认 `false`，BackupPolicy 为 INCLUDE。与固定前版 `c974f7cf` 的真实 format 3 新旧读写及旧版编辑再升级检查覆盖开、关与普通配置、备份四种组合；更早的发布兼容基线未建立。

本轮未运行 Gradle、构建 APK、操作微信界面、跟踪 CI 或下载构建产物。静态合同、SDK 编译和 JVM 替身检查的证据边界见[验证记录](evidence/quote-xiaowei-20261216/REVIEW.md)。

## 预览的 Android 版本兼容性

`main@b1972037` 的 `:app:lintRelease` 因预览读取器直接调用 API 30 才公开的 `Os.fcntlInt` 失败。最低版本保持 API 27。API 30 及以上继续用 `F_GETFL`，API 27–29 在解码线程用 `Os.lstat` 检查 `/proc/self/fd/<fd>` 链接本身的读写位。无法确认只读时拒绝预览并关闭描述符。宿主发送方式、Hook、配置和预览资源上限均不变。

使用 SDK 37 定向编译读取器和协议类，独立 Lint 9.3.0 在 `minSdk=27` 下运行 `--check NewApi --exitcode`，修复前复现 1 个错误（退出 1），修复后 0 个错误（退出 0）。`python3 -B scripts/check_quote_xiaowei_ui.py` 退出 0，覆盖 API 27–29 每版 6 种链接或查询结果、API 30 只读检查及 20 轮窗口关闭。测试使用 Android 替身，完整 Release 构建与旧系统实机预览仍待验证。

## 图片读取与入口复核

2026-12-17，基于 `main@9db02d72`。旧发布包的 `QuoteSourceMedia.validate:79` 对应宽高无效、单边超限或总像素超限。旧版读取器在模拟 `wxgf` 输入上复现相同的异常分支，退出 1。后续用户运行日志报 `IllegalArgumentException @ QuoteXiaoweiStore.read`，表明流程进入助手结果读取阶段；异常具体来源尚未确定。详见[运行错误与挂起修复记录](evidence/quote-xiaowei-20261216/REVIEW.md#2026-12-17-运行错误与挂起修复)。真实结果回图仍待设备复验。

微信 3220 的静态调用依据如下。`classes8.dex` 的 `y1.g(String)` 通过 `z6.E(String)` 读流并判断 `wxgf` 前缀。`classes12.dex` 的 `g61.s0.I` 存在直接保留和调用 `fi5.n0.c(u72.v.class)` 取 `r72.z` 转换两条路径。`classes17.dex` 的 `Rj(String,String,int)` 使用参数 1 时与收图调用一致。按 Smali 确认转换返回 0 后仍需检查输出。

[图片读取器](../runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteSourceMedia.java) 在工作线程使用 `z6.k(String)` 和 `graphics.e.d(String,BitmapFactory.Options)` 做转换前检查，只请求宽高。所有副本再经系统解码器检查宽高。转换异常、失败返回码、空文件、无效或超限输出均不能发布。清理失败保留原占用，关闭时重试。原图交接复核失败会使 [Bridge](../runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiBridge.java) 停止启动改图，[Runtime](../runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiRuntime.java) 保留失败提示供稍后连接的窗口读取。宿主异常原文和路径不进入提示。

分类和返回路径改为黑科技，原 `quote-xiaowei` 路由、配置与备份策略保持。`ChatFooter.Q0(String,Integer,HashMap)` 仍与艾特扩展共享一个物理目标，原有顺序和透传行为保持。未新增 Hook、线程、任务槽、租约或缓存。沿用上表的 5.75 MiB 额度和四个任务槽。全局缓存申报及上限仍为 937,567,368／937,600,136 B。微信原生转换的临时内存峰值待测。

下表各脚本从仓库根目录用 `python3 -B scripts/脚本名` 执行。`--work` 使用独立空路径。配置检查调用原脚本的 `main()`，只更换报告输出目录。

| 检查 | 退出码 | 范围与结果 |
| --- | --- | --- |
| `check_quote_xiaowei.py --work <目录>` | 0 | 命令与事务 206、卡片 193、共享引用 322、发送 165、运行时 495、来源 50，共 1,431 个断言。含边界值、超限、脱敏错误、迟到回执（含失败后迟到原图回调）和 20 轮关闭 |
| `check_quote_xiaowei_bridge.py --work <目录>` | 0 | 生产 Bridge 与生产读取器共同执行 121 个断言。覆盖固定阶段提示顺序、下载原图、结果转换、非零返回仍写入、转换中关闭、安装回滚和任务拒绝。任务交接峰值为 4 |
| `check_quote_xiaowei_session.py`、`check_quote_xiaowei_download.py`、`check_quote_xiaowei_store.py`，分别传 `--work <目录>` | 0 | 会话 93、下载 63、结果读取 177 个断言，另测 SQLite 查询范围与索引 |
| `check_quote_xiaowei_admission.py --work <目录>`、`check_project.py` | 0 | 283 个准入断言和 7 个安装断言，双版准入保持 66／67 与 67／67。目录共 67 项，聊天功能 25 项，黑科技 11 项 |
| `check_quote_xiaowei_ui.py`、`check_quote_xiaowei_config.py` | 0 | 唯一入口与返回路径源码检查，实际 Activity 配合平台替身验证失败提示、一次关闭、禁止发送、处理中同 revision 阶段更新及 5 分钟总等待超时。前版配置与备份 4 组往返通过 |
| `check_mention_8080.py --sdk <已有 SDK 依赖目录> --work <目录>` | 0 | 重新编译 196 项 Java 输入，3180 与 3220 的艾特扩展回归通过 |
| `check_home_bar_ui.py --report-dir <报告目录> --classes-dir <新目录>` | 0 | SDK 37、API 102、Compose 全量定向编译。1,120 项生产输入无变化，80 项依赖，重复类 0 |

媒体和平台回归使用临时文件及模拟的微信服务、解码器和 Android 环境。未运行 Gradle、构建 APK 或操作微信。Android/R8、真实 JNI 和服务端改图、Binder、显示触摸及 60 分钟同条件性能待实机验收。复测时可在测试会话中分别引用之前失败的图片和一张普通小图，检查原图预览、结果对比及关闭后不发送。发送命令会在原会话留下“小薇”，手动发送测试只在确认收件人后进行。
