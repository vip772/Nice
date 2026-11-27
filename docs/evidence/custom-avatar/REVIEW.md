# 自定义头像接入与资源审查

> 本文是原本地移植阶段快照；用户后续已授权整合远端并提交推送。新增整合、当前预算及验证见[整合审查与交付](remote-integration-20261127/DELIVERY.md)。以下未提交状态、旧HEAD与测试输入计数不是最新整合结论，保留原时点事实。

本轮源码及允许的本地验证完成 4/4；Android/R8、ART、真实显示/通知/桌面发布和长期性能未验收。用户最新要求为保留工作区、不暂存、不提交、不推送；该要求覆盖仓库历史的提交默认值。

## 现场与来源

- 仓库 `/root/workspace/Nice`，分支 `dev`。开始续接时 HEAD 为 `e4a3504b7043e61e09866227302656d56c9cab72`，头像代码、配置、UI 和验证已有未提交内容。
- 已先读远端差异，保存工作树 patch 与文件 SHA256，再快进至 `c373e2265fa01b87c26b9d8a24ed7d4e22e6a910`，保留远端底栏组合递归和紧凑设置修复；项目检查入口在不同位置增补，未隐式 stash、未创建本地提交。
- 来源 `/root/workspace/pl` 为只读 `dev@678d1bf887926c077eceacdd17f0989f3bd402dc`。原始自定义头像、媒体导入、范围分类、圆角规则、菜单、桌面和通知依赖均已核查。
- 原生证据基于微信 8.0.78/3180，APK SHA256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`；保留 DEX 与 APK 成员逐字节核对，见 [native-input-verification.json](native-input-verification.json)。它不证明 ART Hook 成功。

## 完整生效链与来源边界

`CustomFriendAvatarSettings` → ConfigSchema/ConfigStore → 统一配置通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures 的真实 `CustomAvatarFeature` → 每代 CustomAvatarRuntime/AvatarTargets → 原生加载、构造、重绑、绘制、菜单、桌面和通知 → 比较恢复/退役清理。

入口「功能 → 美化功能 → 头像扩展 → 自定义头像」，分类无功能 ID 和分类开关；具体功能总开关默认关闭。搜索、已开启目录、路由和设置统一定义；12 个 INCLUDE 配置包含 11 个布尔字段和最多 128 个身份→哈希PNG映射。Nice 主题、选择/返回和全高名单分页遵循现有 UI，未引入 runtime Compose 或 Xposed 兼容桥。

安装仅支持 3180 主进程，使用 application 的宿主 ClassLoader；目标严格校验声明、签名、静态性及返回值。旧头像/桌面具受管理的工作线程 DEX 备用定位；现代重绑方法缺席时沿构造路径，其他必需目标错误将回滚。菜单需 Directory 能力和可用账户数据库；不在主线程查库。UI 选图走系统文档选择，媒体读取由统一 Provider 处理，未新增网络权限/独立线程池。

| 目标 | 签名概要 | 阶段与语义 |
| --- | --- | --- |
| `pluginsdk.ui.u.b` | `(ImageView,String,float,boolean):void` static | 原生成功后应用；重绑前比较恢复；异常不转为成功 |
| `ds1.e.<init>` | `(LifecycleScope,String,float,boolean,String,int,kotlin.jvm.internal.i)` | 成功后弱登记，保留 mask&4 默认 radius |
| `ds1.e.c` | `(e,LifecycleScope,String,float,boolean,String,int,Object):void` static | 按来源在调用前更新绑定，原生一次 |
| `ds1.e.draw` | `(Canvas):void` | 仅本代匹配且图片命中时替换；失败/缺图回原生 |
| `su1.c.f` | `(Context,String,boolean,String):Intent` static | 成功后只在布尔 true 且有 Bitmap 图标时替换 |
| `conversation.s3.onCreateContextMenu` | `(ContextMenu,View,ContextMenuInfo):void` | 成功后仅增添自有条目，保存原 groupId |
| `conversation.q3.onMMMenuItemSelected` | `(MenuItem,int):void` | 仅消费已绑定的实际 MenuItem，一次性移除身份 |
| `NotificationItem.a` | `(Context):void` | 发布前读 `h:String`、`f:Notification` 记弱身份 |
| `notification.e0.b` | `(tm.a):Notification` | 成功后读 payload.o 记返回对象身份 |
| `NotificationManager.notify` 两个标准重载 | `(int,Notification)` / `(String,int,Notification)` | 大图命中时替换副本，所有路径原生同步一次 |
| `conversation.s3.onDismiss` | `():void` | 一条成功观察；清显示菜单弱引用，保留有界待点击身份 |

真实完整参数、调用者、字段、Smali/JADX 差异及来源依赖见 [native-review.txt](native-review.txt) 与本目录 native-*。正常为 11 个修改型物理目标 + 1 个 dismiss 成功观察；未用候选并集冒充实际安装数。

来源的独立朋友圈通知、关键词通知、自定义消息通知、虚拟会话分组和独立圆角功能不在 Nice 当前目录。朋友圈通知偏好保留并在页面说明无独立生产者消费；头像本身不生成通知，不伪造虚拟会话。这些边界不影响本轮原生微信通知头像身份适配。冷通知缺图时当前原生立即发布，后台预热供后续命中，不能承诺每张首次通知都已替换。

## 本次确定性修复

1. 清理重试在恢复已完成后反复排队，导致资源债务无法收敛：`CustomAvatarRuntime.close()` 完成后直接返回，仍保留真实失败重试。
2. 同尺寸 `Bitmap.createBitmap(source)` 可别名：桌面改 `source.copy(ARGB_8888,false)`，避免源缓存 recycle 波及已发布桌面图及重复记账。
3. 冷通知曾挂起 notify 并在解码完成后反射重发，可能较旧通知覆盖较新同 ID 通知、撤销后复活及吞原生异常：删除 Pending/重放/完成回调，只在缓存命中时同步改副本；miss 本次透传。借用原通知不修改，重用对象会清前一联系人身份，未知/null 身份不查 null TreeMap key。
4. 弱原 Drawable 丢失时曾把加工圆角值传回原生：ViewState 另存原始 radius，恢复保留 0、负值、超过自定义 clamp 的原参及 force。
5. 菜单后台快照更新后不刷新当前菜单：复用合并 UI 槽重建仍显示的本代菜单；查询失败清空合格集合并移除陈旧项，后续成功恢复。显示可能经历一次异步查询窗口，原生菜单渲染刷新仍需实机确认。
6. 联系人账户确认/变化取消共享预览队列后，CustomAvatarPreview 未重启：DisposableEffect 加入账户 key，证据见 [APP_CONFIG_AUDIT.md](app-sdk-review-20261127T001200/APP_CONFIG_AUDIT.md)。

## 预算与实际持有

下表均为准入声明，不是实测内存。依据当前生产 FeatureDefinitions/FeatureResourcePlan 实际编译输出 [budget-current.txt](budget-current.txt)，其他功能预算未削减。

| 资源 | 接入前申报 | 本功能增量 | 接入后申报/上限 |
| --- | ---: | ---: | ---: |
| 缓存权重字节 | 383,352,832 B | 54,525,952 B（52 MiB） | 437,878,784 B / 438,304,768 B（418 MiB）；原上限366 MiB |
| 缓存条目 | 21,793 | 2 | 21,795 / 65,536 |
| 修改目标声明 | 419 | 11 | 430 / 4,096；含专用共享分区物理容量480→491 |
| 通用句柄声明 | 1,051 | 24 | 1,075 / 8,192；生成共享句柄分区1351→1376 |
| 显式转交句柄 | 422 | 8 | 430 / 8,192 |
| 通用观察 / after | 32 / 207 | 0 / 1 | 32 / 208；上限4096 / 1024 |
| 后台任务槽 | 58 | 2 | 60 / 2,048；复用两线程 SharedTasks |
| 能力租约 | 45 | 2 | 47 / 1,024；Directory + DEX备用 |
| scoped | 4 | 0 | 4 / 1,024 |

本功能代际清理槽 26。24 通用/8 转交是正常与备用能力、任务、监听和所有者包装预留，不代表同时常驻所有候选 Hook。额外静态专用 KeyedCallbacks 准入为 2 个更新（refresh/menu）和 1 个恢复槽，跨代仍占槽，未新增轮询、定时唤醒或常驻线程。

52 MiB 的构成为两条统一 BudgetCache 计费：图像 44 MiB、状态 8 MiB。图像包括可达图片债务上限32 MiB及最多12 MiB解码/加工工作区；单图≤4 MiB，源和圆角各64项/8 MiB LRU，桌面最多128个原生尺寸输出，待处理键最多128，未回收图片弱债务最多256。预算不足明确拒绝并保留原生显示；已发布位图不主动 recycle，GC 前继续计费，关闭后图片仍可达时阻止新代绕额度。

状态包括 1024 弱 ImageView 恢复义务、1024 弱 Drawable 绑定、256 弱通知身份、64类/每类128字段/最多三层的分类元数据、最多4096菜单身份/512K UTF-16 单元快照、4个弱菜单身份及配置映射；8 MiB为保守权重。恢复义务到限不 LRU 淘汰。原始图片缓存与桌面/圆角分开，避免重复发布包装及无所有权保留；不能据52 MiB权重推算设备内存收益。

附件额度独立于运行时：78→206 个，704→1344 MiB（+128×5 MiB），通用单附件100 MiB不变，头像规范PNG另限5 MiB。引用按内容去重；旧不可变附件仍受仓库物理容量限制，不擅删其他功能历史媒体。校验与发布顺序、容量、回滚、预览和主题详见 [SETTINGS_MEDIA_UI.md](SETTINGS_MEDIA_UI.md)。

## 独立性与兼容

跨 observe/after/scoped/modify 及专用适配器检索 11 个完整目标：当前内置其他功能无同目标修改，不扩白名单或覆盖已有功能。群聊分析、转发、插件的菜单是 chatting.viewitems.o0/r0，头像是 conversation.s3/q3；同名点击不是相同 Executable。可信宿主插件任意动态 Hook 仍按管理器独占拒绝，不能承诺任意第三方脚本兼容。

间接链：头像 setter 会触发莫奈/沉浸已有成功观察；通知是收款/红包通知同一平台发布入口；菜单借用 Directory 账户能力和 SharedTasks，设置预览复用联系人预览队列；备份修改影响所有媒体附件消费者。未改变共享 Hook 回调或通用生命周期管理器。回归使用真实 RuntimeServices/FeatureRegistry 和两个真实所有者 ID 的 setter 成功订阅、双启/闭顺序及80次启停；该结果不等于整套莫奈/沉浸业务或全部内置功能实机组合通过。通知无匹配身份时透传，借用副本保留内容；菜单仅清本功能条目。

关闭和失败：先失效 guard，主线程比较恢复/菜单移除，逐项隔离；保留 setter 后写失败、原生卸载失败及已发布位图债务，下一控制刷新重试。取消 Future 不等于工作退出；在途图片加工不释放占用，迟到结果不能修改新代。无新账号数据库写入。

## 最终验证

| 命令/输入 | 返回码 | 证据与边界 |
| --- | ---: | --- |
| `python3 scripts/check_project.py` | 0 | [日志](final-local/project.log)、[rc](final-local/project.rc)；core严格编译、配置/目录/预算/生命周期和原项目静态守卫 |
| `python3 scripts/check_payment_restore_runtime.py` | 0 | [日志](final-local/restore.log)、[rc](final-local/restore.rc)；真实ConfigStore/归档/媒体代码，Android解码、URI、AtomicFile及数据库为显式替身 |
| `PYTHONUNBUFFERED=1 python3 docs/evidence/custom-avatar/app-sdk-review-20261127T001200/foreground_compile_20261127T0925.py` | 0 | [分项结果](app-sdk-review-20261127T001200/foreground-20261127T0925/result.json)、[输入复核](app-sdk-review-20261127T001200/foreground-20261127T0925/verification.json)；797生产输入，K2/Compose及全javac，80锁定依赖、55 AAR要求/重复类0/真实底栏字节码守卫；894完整输入无漂移 |
| `python3 scripts/check_custom_avatar.py --reuse-sdk /tmp/nice-avatar-app-sdk-20261127T0925` | 0 | [日志](final-avatar.log)、[rc](final-avatar.rc)、[输入](final-avatar-inputs.json)；复用上述完整SDK输出，709生产/465脚本夹具/44依赖无漂移；平台和宿主ABI是明确替身 |
| 当前预算编译报告 | 0 | [报告](budget-current.txt)；按生产record逐字段求和，非运行内存 |
| `git diff --check`及交付输入/文档链接复核 | 0 | 见[最终核对](delivery-verification.json) |

project/restore两组在同一批次1374项生产、构建、脚本、夹具与XML输入前后无漂移，见[结果](final-local/results.json)；其输入与完整SDK及头像专项另按SHA256交叉核对。

头像回归覆盖总开关/各表面/不匹配、旧加载/现代构造重绑/绘制失败回退、原参恢复、12个安装故障位置、setter写后失败、卸载失败重试、1024/1025恢复容量、真实计费准入拒绝与归还、128/129任务键、旧代在途/迟到隔离、80次双顺序启停、通知两个重载/借用副本/未知与复用身份/冷次同步顺序及原异常、桌面布尔条件/等尺寸不别名、菜单首次好友群/伪造同ID/一次点击/异步快照/删除/查询失败恢复/独立关闭。

备份覆盖12项与两附件导出→清空→新安装恢复、原始bin和ZIP、缺/多/损坏/未知/超限拒绝、128/129映射、206/207附件、总量恰好到限/加1拒绝（File元数据替身，不分配1344 MiB）、采样裁方、取消/压缩失败/原始100 MiB拒绝、配置发布失败回滚。

失败记录保留：初始 Paint.setShader/BaseBundle 替身ABI错误、旧core数量断言、通知未知身份null lookup、清理重复派发和旧fixture Future完成早于实际退出的竞态见 initial/resume 日志；后续按原因修正，没有放宽业务/故障断言。旧 page_sdk 使用过时classpath退出1；旧SDK路径前置退出1；两次中断无rc/0 class，原因未知，不计通过、不推断OOM。最终成功只以上表实际工作树证据为准。

## 交付限制

没有运行 Gradle/APK、操作手机或追踪CI。真实PNG解码、宿主ClassLoader/反射隐藏字段、ART构造Hook、系统Binder/通知/快捷方式、菜单动态刷新、关闭时真实渲染缓存及至少60分钟帧耗时/CPU/GC/线程/内存仍待实机；完整 AGP、Lint 和 R8 仍待独立构建验收。设置跳转成功、通知送达、现有桌面图标刷新均不由JVM结果证明。具体手动步骤见[交付记录](DELIVERY.md)。
