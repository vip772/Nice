# 莫奈取色 1.0.86（95）窗口绑定修复

## 实机反馈与证据边界

用户反馈 1.0.85（94）开启莫奈取色后，微信四个主页和聊天页均看不到变化，并提供五张截图与一条 Nice 日志。截图按未生效登记，不计上一版实机验收成功；不把用户头像、联系人或聊天正文复制进仓库。

日志只有模块级“模块加载成功”，记录时间为 2026-11-20 00:01:47.283 +08:00；启动3264ms、配置32ms、功能2969ms。这条信息不包含莫奈开关、已绑定页面或颜色写入统计，不能证明莫奈已修改微信界面，也不足以归因到某个安装错误。

基准：`dev` / `165de85ab57341659c18dfa6a0a125e966a2c80c`，开始时工作区干净，联网读取远端 dev 为同一提交。

## 原因与修复

旧生产代码从 `Activity.getWindow().getDecorView()` 开始遍历，但 `bind(view)` 又通过 `View.getContext()` 逐层解包寻找 Activity。根节点找不到 Activity 时立即丢弃整个节点及所有子树。Android 主窗口会使用应用上下文创建 DecorContext，这个 Context 的 base 并不是 Activity：

- [AOSP Android 15 PhoneWindow.generateDecor](https://android.googlesource.com/platform/frameworks/base/+/android15-release/core/java/com/android/internal/policy/PhoneWindow.java)：主 Activity 窗口启用 DecorContext，以 applicationContext 创建 DecorView。
- [AOSP Android 15 DecorContext](https://android.googlesource.com/platform/frameworks/base/+/android15-release/core/java/com/android/internal/policy/DecorContext.java)：包装应用的显示上下文，而不是 Activity。

这能解释无异常却完全没有界面变化的静默失败路径。之前夹具把 DecorView 直接创建为 Activity Context，遗漏了真实平台窗口的上下文结构；旧的 JVM 通过不能覆盖这一问题。本轮并未读取用户设备的实际 View 树，因此以上是已证实的生产缺陷与平台依据，不能把截图当作对该设备每个内部节点的直接测量。

修复不再从 View Context 猜归属：生命周期／首次引导直接提供 Activity 与真实窗口根，待处理根、遍历会话、View 恢复记录都只保留其弱引用。应用 Context／包装 Context 的根及子控件可在合法窗口内绑定；无法绑定的普通容器不再直接吞掉可处理的子树。排队和实际应用前校验窗口根身份、真实祖先关系、关闭代际及 Activity 状态，移出原窗口、已移除或已销毁页面不再上色。

页面销毁时按记录的 Activity 归属清除排队工作、分离回调与恢复原值，应用 Context 后代也能正确恢复；恢复失败仍逐项隔离并保留记录。WebView、支付、图片、其他 Nice Root 等保护现在检查全部有界祖先，避免已绑定 View 被移动到排除区域后继续着色。

## 标签切换入口与共存

新增一个成功观察：

`com.tencent.mm.ui.LauncherUIBottomTabView.setTo(int):void`，微信3180，宿主实际 ClassLoader，实例方法；启动安装时核对声明类、参数、返回类型及非静态。

该签名已有项目保留的3180原生声明，以及四页沉浸 `source-06` 使用的成功观察依据；本轮没有微信原件，未宣称重新反编译验证。主标签切换成功后只检查0～3索引，在最多16个已登记弱窗口中选择 LauncherUI，合并排队下一批界面处理。观察回调不写宿主对象、不保留参数或接收者，不逐帧／滚动唤醒。

四页沉浸在同一签名使用 `FeatureContext.successfulObservation`；莫奈使用 `FeatureContext.after`，两者由既有成功观察管理器共享物理 Hook，原生调用一次，宿主异常不触发成功通知。无需扩展修改型共享白名单或绕过独占管理。14个原修改目标不变；莫奈的成功观察预算由0增至1，通用18／转交3／单任务与4MiB账本保持；session32保持。正常安装为14修改订阅＋1成功观察订阅，成功观察的共享物理句柄按框架已有独立分区计费。

关联理由：四页沉浸同一标签成功观察及已有背景／系统栏交接；首页扩展／侧屏／置顶分组的根边界保护；所有功能均沿原配置和代际链。新窗口归属不读写数据库、账户、消息发送或支付状态。

## 验证登记

旧版失败已通过实际 Git 基准源码复现：`python3 -B scripts/check_monet.py --production-revision 165de85 --window-only` 归档并编译该提交的生产 core 与莫奈 runtime，编译成功，行为退出1；[旧版日志](old-window-ownership.log)记录 resume／bootstrap 两种路径均为14 Hook、0异常而原背景和后代原色不变，中间应用 Context 容器、同窗新增页面及销毁前着色断言一并失败。未用重写的旧算法替代旧生产代码。

最终检查冻结1123项生产／验证源码输入，前后SHA256完全一致，见[结果登记](validation.json)与[源码输入清单](source-inputs.json)。五项新版／格式检查均退出0，旧对照行为按预期退出1：

| 命令／范围 | 结果与日志 |
| --- | --- |
| `check_monet.py --production-revision 165de85 --window-only` | 旧生产源码编译成功、6组窗口断言失败，退出1；[最终旧对照](old-window-final.log)。 |
| `check_project.py` | 项目守卫、完整core配置／备份／生命周期回归退出0；[项目日志](project-final.log)。 |
| `check_monet.py` | 莫奈原有配置、1050套色板、24轮启停、15处安装失败回滚及新增6组窗口／缓存标签／销毁检查退出0；[窗口日志](monet-window-final.log)。应用Context根及三种Context子控件已由原色变为测试色板，0异常；同一测试在旧源码失败。 |
| `check_monet_tab_sharing.py --work /tmp/nice-monet-window-repair` | 真实RuntimeServices／Registry／Context／SharedHooks／ResourceBudget，4种安装关闭顺序各20轮、宿主一次、原异常、最后卸载失败预算保留／拒绝接管／控制重试与安装回滚，退出0；[共享日志](tab-sharing-final.log)。API102 Chain与宿主声明为明确JVM替身，不执行完整两套渲染器。 |
| 最终莫奈Java文件直接`javac --release 17`，真实Android36 SDK及本轮生产SDK输出 | 退出0；[定向编译](monet-sdk-final.log)。 |
| `git diff --check` | 退出0；[差异日志](diff-final.log)。 |

此外，本轮`check_immersive_first_chat.py`已重新联合编译全部真实core／runtime／script-engine Java与Kotlin，再运行生产沉浸首聊、40轮后台恢复及既有共享消费者80轮启停，退出0；[SDK与关联日志](immersive-sdk.log)。输出中的弃用／冗余检查警告保留。界面与九项配置算法未修改，沿用上一版已通过的Compose页面检查，未把未运行的新APK／R8构建计为通过。

一次测试接线中间态因新成功观察的夹具适配尚未完成而报安装断言失败，补齐真实SharedHooks订阅、精确目标数及第15处安装回滚检查后通过；生产代码不为满足夹具放宽边界。最终测试保留非法外窗／已移除子树拒绝、已绑定View移动到WebView的setter透传、销毁应用Context后代恢复和旧代迟到回调原生只执行一次等断言。

## 验收和交付边界

1.0.85实机结果登记为失败；1.0.86实机待用户复测。新版应重点验证：安装新版并重启微信后，选择明显不同的自定义基色，返回四个主页和聊天页；切换标签、前后台、关闭再开，观察原生背景／文字和已适配控件能否应用与恢复。

本次修复保证的源码范围是窗口绑定与受管理标签唤醒，未扩大到九宫格气泡、自绘图标或网页等原先未适配内容。图片、独立功能配色和支付页面保护仍按原范围。Android/R8、ART隐藏API／Hook、真实像素覆盖及长期性能仍待验收；没有零掉帧或全控件成功结论。

本地不运行 Gradle、不构建 APK、不操作手机、不跟踪 CI。按本项目及会话的现行提交授权，完成验证后统一中文提交推送；提交树和远端／工作区以实际 Git 核对为准。
