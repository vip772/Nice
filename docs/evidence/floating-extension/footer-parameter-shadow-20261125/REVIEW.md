# 同版本悬浮输入框：参数恢复与圆角阴影

## 现场与范围

- 用户反馈：调整任一悬浮输入框参数后聊天界面消失，重启微信才重新显示；截图圈中区域有阴影。当前接续会话未携带原图，不从未见图片推断新的像素位置。
- 仓库 `vip772/Nice`，`dev`，基准 `d7f308c93592e882812f3df304c576a0a1560a03`。接续时暂存区为空；五个既有修改及未跟踪阴影辅助类完整保留并继续完善。
- 用户授权修复后统一中文提交推送，明确不更新版本号。保持 Nice **1.0.119（128）**。
- 固定清单：①现场及定位、②修复与回归、③最终本地检查、④证据与中文提交推送。最终状态以 DELIVERY.md 和 Git 实际核对为准。

## 已确证的缺口及边界

1. `FeatureRegistry.apply/sameInstallation` 对输入框全部字段比较，任意参数变化都会关闭旧代并安装新代。旧基准的恢复扫描仅跳过 RecyclerView，不剪隐藏分支或独立 AdapterView/ListView 分支；无关大树可以耗尽 1024 节点并令整批拒绝。现在排除不可见／未附着分支、RecyclerView 和 AdapterView；额度仍为 1024／32，保持先完整收集再修改。
2. 缓存聊天在同一个 Launcher 内显现不保证再次 resume 或 attach。旧基准 `ChatFooter.C1(int):void` 成功后的回调对未知 state 直接返回。现在只在 Footer 已附着、可见且直接父容器是已校验 ChattingScrollLayout 时，通过已有回调接管、挂监听和应用当前参数；重复事件不重复挂监听。
3. 旧基准在卡片整个圆角 outline 上投射 elevation 阴影，不能保证透明角落无投影。现在保留原生圆角裁剪与 elevation/Z，outline alpha 设为 0，改由有明确所有权的 Drawable 在卡片**整个矩形外**绘制阴影，圆角透明区也在排除范围。原有阴影设置仍决定外部软边宽度，0 值不绘制；未修改背景、触摸或原生动画 alpha。

前两项能证明**漏接管／样式恢复失败**，并未取得能将其唯一归因为“聊天整页消失”的设备进程内证据。因此不将本次 JVM 通过登记为整页消失的实机根因或已通过验收。

只读核对了本机 3180 `ChatFooter.smali` 的 C1 方法（原始来源 `/sdcard/Download/wechat8078_decoded/smali_classes3/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.smali`，7126–7444）：它写入 Bottom.height=A3、D2 路径 Footer.bottomMargin=-A3，并调用 AppPanel.setPortHeighPx(B3)。本轮新增回归模拟这些明确写入后再交给实际生产回调，检查重装接管与关闭后的原生基线还原。未完整模拟 C1 的所有副作用、ChattingScrollLayout 的测量／滚动实现，不能据此排除实际宿主尺寸或滚动残留。

## 完整链、独立性与共存

配置持久化／通知 → HostRuntime.refresh → FeatureRegistry.apply → FloatingExtensionFeature.installFooter → FloatingFooterInstaller → FloatingChatFooter，保持原链不变；恢复由既有 Activity resume/bootstrap 和精确 C1 成功回调驱动，无轮询。旧代先失效，清理完成通知仍等待 UI 所有权与账本真实完成。

目标仍限微信 8.0.78（3180）主进程和宿主加载器。未新增／替换 Hook、白名单、配置字段或页面。C1 的完整签名为 `Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->C1(I)V`，实例修改包装，宿主先执行一次且失败原样传播；成功后才尝试本代可见聊天接管。其余同目标标题栏、沉浸、快捷引用的共享顺序和宿主至多一次语义保持。

关联验证选择标题栏／输入框实际安装器、共享浮窗管理器和恢复账本、沉浸背景／系统栏交接及莫奈相关项目回归；未变更公共适配器接口，不对无关功能新增组合排列。设置、搜索、目录、备份字段和版本文件均不改变。

## 阴影所有权与预算

`FloatingFooterShadow` 是现有 Footer UI 所有者的有界子资源，在第一次 overlay.add 前保留。每 Footer 最多三个卡片，每代最多 32 Footer，故上限为 **96 Drawable／768 预分配软边层**。没有 Bitmap、软件层、模糊依赖、线程、任务、额外监听或 Hook。96 是所有权上限，不是进程内存实测值。

- 只使用已知 ChattingScrollLayout 作为 overlay host；更新最多经过 48 个精确祖先，不搜索窗口或消息树。draw 只读缓存图元，不遍历或分配工作区。
- 支持布局坐标、平移、祖先 scroll、矩形裁剪及原生后代 alpha；不重复计算 host 自身变换／滚动／alpha。不支持的中间缩放、旋转、旧式动画和非矩形裁剪隐藏这项装饰，待普通事件恢复支持条件后重算，不强行修改宿主状态。
- 下置模式传实际 outline 截短高度，上置分别使用输入行／真实工具／表情内容高度，避免用全高占位壳投影。
- 替换旧卡片、状态回收和关闭时先清除对应阴影；detach 立即隐藏。add/remove 写前或写后抛错均保留确切旧 host 与清理债务，显式重试成功后才释放。卡片另保留 `retiring` 标记：A→B 退役中途失败后，即便原生切回同一 A，也必须重试原阴影与账本清理，成功后才新建卡片，不能重用已关闭的阴影。旧代未清完时不能安装新代。

管理器声明保持 **11 修改／16 通用句柄／3 转交句柄／1 DEX 租约／0 任务**；不增加新 FeatureContext 句柄，子资源计入原有有界 Footer UI 所有者并随其 DeferredCleanup 完成。全局上限不调整。当前 32 项定义的声明总额为修改 393、通用 1007、转交 409、observe 32、任务 58、缓存 21755 条／100237312 B、租约 41、after 204、scoped 4；这些是定义声明总额，**不是同时安装的物理 Hook 数**。各类别上限、原值／增量及子资源封套见 `budget.json`；本轮声明增量全部为 0。

## 验证证据与失败记录

最终命令、返回码、输入哈希及日志保存在本目录各验证子目录。旧基准负对照使用 `--floating-ref d7f308c` 编译实际旧 Kotlin 生产文件，不以手改坏的新源码代替旧版；`old-recovery/result.json` 记录退出 1，`suite.log:18` 为隐藏大分支耗尽额度后不能接管可见输入框的断言。原阴影辅助类未在旧版本发布，不将其作为已发布失败对照。

新增回归覆盖无关 5000 行隐藏／INVISIBLE／ListView／RecyclerView 分支、同 Activity 缓存显现、六参数 20 轮换代、上置／下置下原生 C1 明确尺寸写入 40 轮及原生基线还原。绘制命令回归覆盖矩形四角零覆盖、外部软边与阴影参数、原生 alpha／可见性、滚动／矩形裁剪／不支持变换、下置截短高度、稳定帧工作区复用及 add/remove 失败重试；实际 Footer 注册器另覆盖 overlay 清理失败时保留代际和预算，以及移除前失败／移除后抛错两种 A→B→A 同身份回归、无重复添加与最终清零。

接续核实上一轮验证进程仍在运行，没有重跑或覆盖；最终 `final-1/summary.json` 收齐五组退出 0、1255 项输入前后一致。随后独立只读审查发现卡片同身份回归会复用关闭失败的阴影；新增回归先运行实际修复前工作树，在 `retirement-before/suite.log:22` 复现 `Floating footer shadow closed`，`result.json` 记录退出 1。修复前输入哈希及相对 d7f308c 的 Footer 差异同目录保留，这一失败来自未发布中间稿，不冒认为旧发布版故障。最终 `retiring` 修正后的完整验证另存 `final-2/`，**五组全部退出 0，1255 项生产与验证输入前后哈希一致**；每组命令、起止时间及结果见[最终汇总](final-2/summary.json)，交付范围与 Git 闭环条件见[交付记录](DELIVERY.md)。旧成功／失败记录均保留。

`retained-shadow/` 保留接续时已存在的专项通过日志与人工去掉矩形排除后的阴影负对照；后者只证明断言能拒绝错误绘制，属于合成检查，不是已发布旧版或实机证据。

上述 Canvas、View、原生业务方法与 API102 执行体均为明确 JVM 替身，断言调用与状态，不是 Android RenderNode 像素或 ART 证明。失败／中断记录保留，不因后续成功覆盖。

## 尚待实机验收

1. 任一参数修改后从 Nice／微信设置返回已有聊天，无整页消失，无需重启；同 Launcher 缓存返场、上置↔下置、IME／表情／工具切换。
2. 输入行及表情／工具四角无异常阴影；阴影 0／默认／最大、浅深色与原生淡入淡出下的实际显示、裁剪及层次。
3. Android/R8、原生 ART Hook、触摸／横竖屏／系统栏，以及同条件至少 60 分钟帧耗时、CPU、分配／GC 和内存趋势。

未运行 Gradle、不构建本地 APK、不操作手机、不跟踪或轮询 CI。若新版仍出现整页消失，需要由用户显式开启后取得根／列表／Bottom 的 parent、LP／测量高度、margin、translationY、visibility／alpha 等有界结构事件，才能继续归因；不以强制显隐、盲目全局刷新或热更新掩盖。
