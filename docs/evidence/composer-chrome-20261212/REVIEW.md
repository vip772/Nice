# 悬浮输入区合框与 PL 消息观察恢复（1.0.139／148）

基准为干净的 `dev@c633a97ef1257d54676c46d5b8b14648612e5bdb`，宿主范围仍为微信 8.0.78（3180）主进程。版本、配置、备份格式和开关均未改动。

## 证据与处理

1. **脚本错误。** 截图的 `feature.lifecycle.script_plugins` 指向 `HostPluginRuntime.reconcileStoredInserts`。本机现存 Nice APK 的 DexSQL 调用者、JADX 和 Smali 证实该方法将缓存预备、3180 ABI 解析和订阅失败统一报成不带 cause 的 `IllegalStateException`，旧记录不足以确认首次触发原因。已核对观察目标 `com.tencent.mm.storage.f9.Bb(e9, boolean):long` 与原生读回 `f9.Ya(long, String)`、`qf5.k0.B(String, String[])` 签名。正常落库和原生返回值不改；错误保留 cause，现有日志仅输出原因类型，不输出异常内容。另修客户端重新启用时的恢复缺口：群历史仍需观察器时，即使已有注册尝试失败，只要真正出现新的 PL 入库回调所有者，就重新申请一次；未变化的邮箱请求不重试，旧清理债必须先退出。没有切到另一消息流或扩大 Hook 白名单。
2. **独立黑块。** 3180 `t8` 的文字入口容器 `d9e`（`0x7f0a1c39`）位于当前悬浮卡片 `bl8` 内，`ChatFooter.C(Context, boolean):void` 会向 `N`／`d9e` 重写 `e0.v1`、资源背景或叠层背景（DexSQL → JADX → Smali）。旧悬浮样式只管外卡，没有接管这层内填充。新样式在已识别的同一输入树用无绘制背景取代内填充，由外卡提供唯一表面；语音按钮、编辑器操作、原生面板及背景交接保持。复用已有结构绑定和绘制前回调；仅在背景身份变化时写入，关闭恢复最新原生值，而非去掉全局深色。截图未录到实际写入者及帧序，不能唯一归因设备上的每次黑块。
3. **固定合框。** 原 `findToolbarHost` 先按 `[0,1]` 定位；`t8` 初始为 `[blr, bl8]`，悬浮输入框将 `ChatFooterBottom` 上置时插入第 0 项，原索引就会命中 `blr`。改为按 `bl8`（`0x7f0a0f94`）识别同一已知根的直接子项，工具栏作为首行处于圆角输入框内，两者分别开关；不加套壳、不改触摸／工具事件、上置菜单仍独立，不改变未知布局的旧回退。

## 生命周期与验证

- 安装器和原生 Hook 目标未新增、删减或替换。工具栏继续由 `ChatToolbarRuntime` 持有注入行，悬浮输入框继续经 `FloatingMutationLedger` 和 `MonetSurfaceHandoff` 管背景；逻辑背景读取／恢复尊重沉浸持有者。PL 观察仍通过原 `successfulObservation` 作用域，仅在原生入库成功后派发给有效消费者，失效回调／最后租约释放行为不变。
- 新增资源仅为每个现有 Footer 状态最多一个 `d9e` 弱引用、一份无绘制背景和已有恢复账本中的一个受管记录（32 个活跃 Footer，512 个账本槽不扩）。工具栏扫描仅为已知输入根的直接子项，插件比较最多四个运行 owner。无新任务、线程、监听、轮询或额度。项目缓存申报仍为 931538056／931570824 B（非 RAM 实测）。

| 检查 | 本地结果 |
| --- | --- |
| `javac --release 17` 对生产 `HostPluginRuntime.java` 使用现有生产依赖和 Android SDK 定向编译 | 0 |
| `check_plugin_services.py room-history` | 0；旧请求无重试，真实新增 consumer 后恢复，群历史和独立插件保持，消息投影、配额和失败清理回归通过。 |
| `check_floating_install.py --sdk <生产依赖> --suite all` | 0；工作树 Kotlin／Java SDK/API102 编译，内填充两模式 40 轮、晚写、原生背景恢复，现有安装、解绑、阴影及列表避让通过。 |
| `check_chat_toolbar_runtime.py --sdk <生产依赖> --suite all` | 0；工作树 SDK/API102 编译，两种挂载顺序 20 轮、缓存重挂、清理和原动作／回复链回归。对照已核实输入等同基准的旧工具栏编译产物，新增合框断言按预期退出 1。 |
| JDK 17 `check_project.py` 与 `git diff --check` | 均为 0；项目守卫、预算、生命周期和差异格式检查通过。 |

详细回执保存在 `/storage/emulated/0/1-Nice备份/composer-chrome-20261212/`。首轮两处检查缺少现行 `EmojiChoiceProtocol` 生产依赖，另有 `PixelFormat.TRANSPARENT` 替身缺口；均只补实际依赖／平台签名后复验，未放宽断言。

未操作微信界面、运行 Gradle、构建本地 APK 或跟踪 CI。上述为源码、SDK 定向与明确 Android／微信／API102 替身验证，不替代 R8、ART、像素实际显示或同条件长期性能验收。新版实机需对照文字／语音、输入法与表情面板切换、会话返回与两种开关顺序；另观察是否新增同类插件报错，旧历史记录不能当复发证据。
