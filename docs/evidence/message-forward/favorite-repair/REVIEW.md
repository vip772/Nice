# Nice 1.0.53（62）收藏入口与语音修复审查

## 基准与固定清单

- Nice：`/root/Nice`、`dev`，本轮基准 `7836ca48e69f6ed6984166a4085c601c535fdcad`，开始修复时与 `origin/dev` 一致。本轮中断恢复后重新核对 HEAD、工作区、已有差异、规范、证据和当前源码，保留全部历史未提交修复及夹具。
- 只读参考 pl/dev：`678d1bf887926c077eceacdd17f0989f3bd402dc`，工作区干净，本轮未修改。宿主为微信 8.0.78 / 3180、主进程 `com.tencent.mm`，使用注入 Application 的实际 ClassLoader，原生 libxposed API 102。
- 用户反馈：从设置进入收藏后长按转发无效；聊天「＋ → 收藏」选语音显示原生不支持。本轮只修复收藏入口及其发送所需链路，不把历史 N转发四项或右划文字／图片验收转记为本轮通过。
- 固定源码清单：①根因与原生依据；②生产修复及资源；③固定输入最终验证；④文档、统一中文提交、推送与远端核对。①至③完成 3/4，④以实际 Git 结果闭环。收藏新版实机 0/2。

## 已确认的原生失败条件

`fc.onItemLongClick` 按表头和位置调用 `adapter.c.i(int)`，新版分支经 `de2.o.a(...)` 注册 `de2.m` 创建菜单、`de2.n` 处理点击；只有旧分支回退 `gc/hc`。原实现只覆盖旧入口，不能接管新版菜单。本轮增加新版两个精确 Hook，同时按真实字段／adapter／表头偏移读取收藏；删除递归页面扫描、猜测相邻行及跨页面 pending ID。当前 MenuItem 只绑定正 localId 与 Activity 弱引用，消费后清空，重复点击不再次打开。

`FavSelectUI.onItemClick` 从 `View.tag → zd2.g.a → tc2.m3` 取得收藏，类型 3 直接显示资源 `0x7f10000a` 的原生不支持。`onCreate` 已从筛选排除集合移除类型 3，因此无需复制列表创建或新增显示／filter Hook。本轮接管真实语音点击，保留其他类型及普通浏览的原生执行。搜索／筛选还要求页面 `key_search_type=1`；目标只取当前 Intent 的 `key_to_user`，缺失／不合法时提示失败，企业会话明确暂不支持。

原实现另把 `tc2.h5.H(long)` 当作具体方法交给禁止抽象声明的 `ForwardTargets.exact`。真实 DEX 为 public abstract、flags=1025、code_offset=0；旧夹具误写成具体类。修正夹具为接口并通过实际服务对象分派后，旧实现复现初始化失败，见[抽象合同失败基线](abstract-contract-baseline.log)。生产代码保留精确参数、返回类型和非静态校验，通过 `ph5.n0.c(tc2.h6.class) → fav.o.sj() → h5.H(long)` 在具体存储对象上调用，不把接口方法当作物理 Hook。

`FavoriteVoiceDetailUI` 把 `rq0.y` 传入 `s2.Z(long)`，后者除以 1000 显示秒数，故原始字段单位为毫秒。发送直接使用原生正毫秒值，保留最小值保护，取消依据数值大小猜测秒／毫秒的逻辑。

[真实声明](host-3180-contracts.json)覆盖 23 个方法（14 个收藏 Hook 及 9 个直接调用依赖）、21 个字段和 `m3 → im.o3` 继承；[脚本](host-3180-audit.py)核查访问属性、静态／实例、抽象合同及 DEX SHA256。另有 [12 段方法体依据](native-body-review.json)，包含新版长按委派、选择页分支、创建筛选、旧菜单索引和时长换算，保留来源、哈希及摘录。这些证据只证明本地 3180 DEX 声明和静态方法体。

## 生效链、目标与协作语义

四个默认关闭开关、统一配置、INCLUDE 备份与路由保持。链路为 `MessageForwardSettings → FeatureDefinitions → ConfigStore／宿主通知 → HostRuntime／FeatureRegistry → RuntimeFeatures → MessageForwardFeature → MessageForwardInstaller → MessageForwardHooker`。安装仍在 worker 校验包名、版本／进程、加载器、账号、宿主 DIRECTORY 能力、精确声明和预算；缺失、冲突或不足时失败关闭并回滚。仅 `FAVORITE_ENABLED` 开启时安装收藏目标，无新配置。

新增六个独占实例修改目标，返回类型均为 void、声明均为 public 非抽象，完整签名如下：

| 声明类 | 方法与参数／返回值 | 阶段与宿主执行 |
| --- | --- | --- |
| `de2.m` | `a(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V` | 先执行原生一次，成功后添加自有菜单；异常继续传播 |
| `de2.n` | `onMMMenuItemSelected(Landroid/view/MenuItem;I)V` | 仅消费自有菜单 ID，其余原生一次 |
| `com.tencent.mm.plugin.fav.ui.FavSelectUI` | `onItemClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)V` | 仅语音选择进入确认，其余原生一次 |
| `com.tencent.mm.plugin.fav.ui.o9` | `onItemClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)V` | 选择模式语音进入确认，普通浏览原生一次 |
| `com.tencent.mm.plugin.fav.ui.j2` | `onItemClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)V` | 同上 |
| `com.tencent.mm.plugin.fav.ui.p5` | `onItemClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)V` | 同上 |

真实管理器跨 modify／observe／after／scoped 检查占用。生产源码检索未发现新增六目标的其他所有者；均经本功能 `FeatureContext.modify`，不扩大共享白名单。继承的 Activity 销毁观察仍复用已有生命周期方案。旧八个收藏菜单 Hook 保留，收藏合计 14，四入口全开 27 个物理目标（24 修改＋3 成功后观察），不是直接调用依赖的并集。

既有聊天菜单两目标继续与 `script_plugins` 共享，转发完成 `MsgRetransmitUI.i7(String)` 继续与 `swipe_quote` 共享，适配器顺序、参数可见性、短路、异常及宿主至多执行一次语义不变。共同夹具改变触及 N转发与右划媒体直接消费者，因此最终两套全部复跑。关联安装图选艾特、防撤回、红包、收款、余额、插件、消息详情、右划和 N转发：依据为共享目标、任务／宿主域、发送及消息绑定依赖。九功能合计 `87+27-1=113` 个物理目标；不把该安装图称为所有功能业务验收。

无新增数据库观察、消息消费或其他功能配置写入；收藏查询和下载使用本 owner 账号，语音新记录及回滚沿用本功能既有 `ForwardVoices`／文件资源，不借用右划或支付功能的业务所有者。任意可信脚本对反射／SQL／JNI 的副作用仍需逐脚本审查。

## 语音发送、生命周期与资源

点击显示「发送收藏语音／发送到当前聊天？」确认，经现有受管批次发送；取消不发送。全部步骤成功、未停止且同代有效时才结束选择页。失败／关闭／超时不把页面退出当作成功；原生上传队列接受也不等于接收方已送达或可播放。

`FavoriteVoiceSend` 先读取类型 3 的单个数据项，本地／VFS 路径有效后在 worker 物化文件并交给既有语音发送器。缺文件只调用一次 `tc2.s2.F0(tc2.m3,true)`；随后每 500ms 由受管 callback 触发 worker 探测，截止 60 秒。等待期间不占 worker 睡眠，不新增线程／常驻轮询；关闭、账号变化、取消、队列拒绝、下载异常或截止时间阻止后续发送。原生请求构造使用现有受管主线程 Looper，文件／编解码／网络保持 worker。

- 声明预算不变：`FeatureBudget(24,64,24,0,4,16,4*1024*1024,2,4,0)`。安装期实测独占修改 21/24、专用共享修改 3/3、转交句柄 15/24、通用句柄 42/64。活跃收藏发送专项的特定安装路径转交句柄 12/24，不能把不同路径当成全开数值。
- 继续使用全局两条共享 worker，本功能执行＋排队最多 4；主线程回调每代最多 32、跨代预算总／owner 上限 128。收藏待发送语音另受固定全局／本功能跨代 16 个准入限制，第 17 个明确拒绝。语音物化文件最多 10MiB，并受原临时文件 32 个／256MiB、保留引用及语音转换预算约束，未增加额度。
- FutureTask 在提交前发布，队列 Future 同步登记；取消竞态不会丢失中断请求。若底层下载不响应中断，Operation、permit 与 DeferredCleanup 继续保留到真实 worker 退出，不把取消当作释放，旧代占用不能在重开后绕过。
- 批次用 serial 防止迟到语音回调推进旧步骤，完成只通知一次；语音后续内容和不同接收人保持原节奏，失败沿原规则跳过当前目标剩余项。`CustomMassSendSender` 完成与停止判断纳入 `!context.isActive()`，关闭后不再调度文字，也不报告未停止。
- MenuItem 弱键仅绑定当前菜单、页面弱引用，消费或关闭清空；普通浏览不创建发送任务。关闭先使代际无效，再逐项取消／清理；底层既有卸载失败、回滚和清理失败保留／重试语义沿用生产管理器。

## 验证、失败记录与边界

最终运行器为 [run-final.py](run-final.py)。[最终结果](final/results.json)中四组检查均退出 0；[前快照](final/inputs-before.json)与[后快照](final/inputs-after.json)的 883 个生产／验证输入 SHA256 一致，包括原生审查脚本、运行器和方法体摘录。最终代码之后只补文档及交付 JSON，提交前再次核对完整当前输入集合。

| 命令 | 返回码 | 主要覆盖 |
| --- | ---: | --- |
| `python3 -u scripts/check_forward.py` | 0 | 生产 SDK/API102 编译、全部转发专项、27 目标逐处失败回滚、113 目标组合及 80 次整图重开 |
| `python3 -u scripts/check_swipe_quote.py` | 0 | 共享夹具直接消费者、三所有者行绑定、左右划、文字／图片／视频／语音、拒绝及回滚／清理重试 |
| `python3 -u scripts/check_project.py` | 0 | 架构守卫、功能目录、资源／代际、配置及备份／迁移等既有回归 |
| `python3 -u docs/evidence/message-forward/favorite-repair/host-3180-audit.py` | 0 | 23 个真实方法、14 个 Hook、21 字段、继承及抽象存储声明；不执行宿主 |

`ForwardFavoriteChecks` 覆盖旧／新版／搜索／筛选菜单、表头及偏移、回收旧 tag、设置路径无需先进入聊天、重复点击、四选择签名、浏览／非语音保留、Intent 收件人、确认取消、抽象存储真实分派、完整确认至批次及上传构造、本地／下载后发送、1ms／500ms／7500ms、只下载一次、60秒截止、关闭／取消、callback／worker 拒绝、16+1 准入、下载失败、不合作下载保留计费、一次性完成和无迟到推进。混合收藏语音＋文字、多收件人、上传拒绝和关闭均验证；主转发专项保留其他类型和既有发送回归。

生产管理器和安装器覆盖四开关 16 种状态、独立配置、两种开启／关闭顺序、配置稳定性、27 个安装故障、关联图反向失败及恢复；共享三目标和插件实际菜单／BeanShell 回归继续通过。平台窗口、调度、文件可用状态、宿主数据库／下载／请求／网络及 JNI 编解码仍有明确 JVM 替身；真实 DEX 仅提供合同和静态方法体依据。

历史开发失败日志原样保留，不作最终通过证据：组合旧断言的 21 目标计数、夹具／服务分支遗漏、异步关闭状态和时长判断已在对应最终用例复核；两次原生审查失败指出真实 `h5.H` 抽象合同。`final-before-abstract-contract-fix/STATUS.json` 明确标记 superseded，旧最终运行已停止，不引用其局部 PASS 为最终验收。唯一完整最终结果使用 `final/`。

未运行 Gradle、未构建 APK/R8、未操作用户手机，也不追踪 CI。用户下一次统一实机复测：设置路径收藏长按及所选动作可用；聊天「＋ → 收藏」语音在好友／群聊实际发送、播放、时长正确，并覆盖未下载、取消和功能关闭。当前两项实机 0/2；Nice 1.0.51 N转发基本实机 4/4 与右划文字／图片历史确认保留，1.0.52 视频／语音仍独立 0/2。Android/R8、ART、真实网络／异步文件读取以及至少 60 分钟同条件内存、线程队列、CPU／GC和滚动流畅度待验收，不给出未测内存收益或全项目兼容结论。Git 交付见[交付核对](DELIVERY.md)。
