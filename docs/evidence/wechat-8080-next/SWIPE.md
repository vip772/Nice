# 快捷引用复读双版本适配

2026-12-15，`dev2@b43f147b`，Nice 1.0.139（148）。微信 8.0.78（3180）和 8.0.80（3220）均已通过正式能力清单的定向编译与 JVM 回归。微信进程内的触摸、输入法与实际媒体业务待验收。

## 启用与行为

`swipe_quote` 只在微信主进程运行。路由 `swipe-quote` 和两个独立设置 `quote_enabled`、`repeat_enabled` 保持默认关闭并参与统一备份。安装链为 `FeatureRegistry → SwipeQuoteFeature → SwipeQuoteInstaller → SwipeHost → SwipeQuoteRuntime`。安装工作线程通过宿主 Application 的类加载器解析目标。两版均要求 `DEX`、`DIRECTORY` 和 `SWIPE_QUOTE`。3220 不依赖 `LEGACY_CONTRACTS`，未知档案拒绝安装。3180 的 DEX 备用定位只用于原有目标。

- 左划 52 dp 调原生引用并聚焦输入框。纵向滚动和未过阈值的动作不触发引用。拦截与触摸回调去重，复用行时只恢复本功能持有的视觉修改。
- 右划 92 dp 显示原指纹图标确认层。点空白取消，确认时再核对来源行、页面和会话，重复点击只接受一次。保留文本、名片、位置、表情、应用消息、引用、图片、视频及语音分支和原有支付排除。
- 账户未就绪或目录与当前账户不一致时，在建立文件和页面监听之前进入 `WAITING`。恢复后按原设置重装。切换账号会使旧代业务失效，旧语音记录的回滚仍要求原账户。

## 核对的宿主声明

3180 使用 [旧版声明清单](../swipe-quote/host-3180-inventory.json) 和本机保留 DEX。3220 核对用户提供的 APK 的 DexSQL 声明和方法体。表内数字为 3220 各 DEX 的 `method_idx`。本机分析目录为 `/tmp/nice-swipe-next-gM04joLU/`，其中有 `targets.txt`、`more.txt` 及方法反汇编。原 APK、DEX 和反汇编留在本机。

| 路径 | 3180 | 3220 与选择依据 |
| --- | --- | --- |
| 聊天整行绑定 | `adapter.k.E0(vv5.s0,int)` | `classes11.dex` 的 `k.C0(qw5.s0,int)` 16634、`getItem(int)` 16655。复用 `ChatBindingContract` 的 `itemView` 与指定位置消息，只接收 `storage.f9` 或 `qm5.d.d → xn5.a.b → f9`。未知包装清空旧目标。 |
| 触摸与进出会话 | `RecyclerView.onInterceptTouchEvent`、`onTouchEvent`，`ChattingUIFragment.a1/c1` | `ChattingRecyclerView` 继承的两个 `MotionEvent → boolean` 方法在 `classes18.dex` 2353、2360。`classes11.dex` 的 `Z0/b1` 16516、16517 对应进入和退出开始，`c1` 已是退出结束。 |
| 原生引用 | `ChatFooter.V1(String,long,p95.i)`，`m` 持有的 `st5.i.g()` 返回 View | `classes4.dex` 的 `I1(String,long,ga5.i)` 23854 含无效引用 ID、读取消息和撤回分支。`onAttachedToWindow/onDetachedFromWindow` 24042、24044。`m` 对应 `nu5.i.i()`。两版都没有 `U0(boolean)`，已移除错误调用。 |
| 转发完成 | `MsgRetransmitUI.i7(String)` | `classes11.dex` 的 `D7(String)` 25338 写入 `SendMsgUsernames`、`sendResult` 并设置结果。`A7` 调用该方法，不能替代完成回调。仅携带本功能复读标记的页面被消费。 |
| 分表和原消息 | `storage.f9.Za/O3 → e9` | `classes15.dex` 的 `g9.mb(String)` 25448 取分表，按本地 ID 和会话读取后，以 `msgSvrId` 调 `g9.U3(String,long)` 25408 取得 `f9`，再核对本地 ID 和会话。`O3` 在新版按序号查找。游标由调用方关闭，保留 `lvbuffer` 回退。 |
| 图片与视频 | `l51.b1.ej → l51.l0.C2`、`wb0.b.tj` | `g61.a1.Hj → g61.k0.M2(f9)` 41864 取原图，`mc0.b.Xj(String,boolean)` 47088 处理图片 token，VFS 为 `z6.E` 30283。视频 43 和 62 映射到原生类型 1 和 11，`Retr_File_Name` 直接保留原消息记录 token。新版测试移除旧视频路径服务和路径注入。 |
| 语音与引用 XML | `b41.y1`、`v61.d1/c1/o`、`gp0.j1`、`dx0.r` | `w41.z1` 与 [双版语音](VOICE.md) 的只读路径和时长元数据。`q71.e1` 注册、完成、回滚，`q71.o` 依赖 Looper 的构造放在主线程，文件及网络仍在工作线程。`zp0.j1.e → s1.h(n1,int)` 入队，引用消息复用 `xx0.r.v → k0.O`。本功能只取得自己的档案。 |

## 共享与资源

仅开启引用有 7 个物理 Hook，开启复读有 8 个。4 个成功后观察分别用于页脚挂载、卸载和聊天进入、退出。聊天整行绑定由 `SharedChatBindings` 按精确目标共享，转发完成由 `SharedForwardTargets` 限定为 `message_forward` 与 `swipe_quote`。两版均以复读真实安装器和两个相关订阅测试双序启停、单独关闭、同一物理 Hook 身份、普通完成仅执行一次、标记完成仅消费一次及部分安装失败后同伴继续工作。3180 另运行消息详情、艾特扩展和防撤回的真实安装器组合。3220 这组测试只覆盖其共享目标，完整关联安装器由各自专项验收。

保留原 `FeatureBudget` 的 8 个修改目标、24 个通用句柄、8 个 owned、2 个任务槽、8 个缓存条目、4 MiB 权重、2 个能力租约及 4 个 after。4 MiB 为资源准入值，未测进程内存。主回调全局 16、每功能 8，清理回调全局 4、每功能 2。临时磁盘 128 MiB、最多 8 件且每类 4 件，最多 4 笔待回滚记录。原生转发页持有的文件保留到页面销毁，失败清理持续计费并允许重试。无新增线程、轮询、配置或全局上限。

## 验证记录

仓库根目录，JDK 17，使用既有通过校验的 SDK 作为其余依赖。每轮选择新的输出目录。脚本使用 Compose 编译器插件重编 core、正式清单、共享管理器、复读代码、语音元数据、消息存储和支付网络/XML 适配器，然后用独立的宿主替身目录及 JVM 分别运行两版。

```sh
SDK=/tmp/nice-dev2-entry-stage/sdk-final
S=/tmp/nice-swipe-next-gM04joLU
flock /tmp/nice-next-jvm.lock python3 -B scripts/check_swipe_8080.py \
  --sdk "$SDK" --work "$S/formal2"
```

| 本机日志 | 结果和说明 |
| --- | --- |
| `compile-1.log`、`pre1.log` | 定向编译退出 0。首次候选运行退出 1，公共余额替身引用的 `CustomBalanceRuntimeChecks` 缺失，已补入该测试依赖。 |
| `pre2.log`、`pre3.log` | 退出 0。3220 仅在临时候选驱动中加入专有能力，未计入正式结果。后者增加输入入口、原消息身份、XML 和两条图片路径检查。 |
| `formal1.log` | 退出 0。正式清单下首次双版重编及回归通过。 |
| `account-before.log` | 退出 1。以 `formal1` 的生产类运行新增切换账号负例，第 7 行确认目录账户不匹配时已经登记监听。校验前移到 `SwipeFiles` 和生命周期监听创建之前。 |
| `formal2.log` | **退出 0**。第 47 行为 181 Java 和 17 Kotlin 共 198 项当前输入，第 52–66、71–84 行分别为 3180、3220 结果。两版均覆盖账户等待与恢复、逐项撤销能力及资源清零、未知版本拒绝、20 轮重开、8 个安装失败位置、手势和确认、聊天退出、消息身份与图片路径、视频 token、语音 60000 ms 与 460000 字节分界、请求超时与取消、文件和界面清理重试。新版另覆盖聊天行复用时拒绝未知包装，且只读指定位置。 |

专项使用真实功能注册、安装和资源管理逻辑。Android、宿主、目录、网络及原生媒体方法体由 JVM 替身提供。未运行 Gradle、构建 APK、操作微信或实际发送。Android/R8、微信 ART、真实页面及手势、键盘、音频编解码、媒体与消息投递、覆盖安装和两版至少 60 分钟同条件内存、CPU、帧耗时及 GC 均待实机验收。
