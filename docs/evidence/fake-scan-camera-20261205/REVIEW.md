# 模拟相机扫码接入与资源审查

## 任务现场与边界

- Nice `/root/Nice`，分支 `dev`，基准 `60d7e084e620b38127dabd8a803bac61a9be9de4`；开始和恢复现场均干净，暂存区为空。
- 来源 `/root/pl`，dev `678d1bf887926c077eceacdd17f0989f3bd402dc`；三个来源功能文件及其旧框架接入已完整阅读，来源仓库保持只读。
- 初始本地移植阶段未授权暂存／提交／推送；用户随后明确要求“全部完成后核对远端提交推送”，已覆盖该阶段限制。与资料页修复统一交付，见[统一交付](../scan-profile-publish-20261205/DELIVERY.md)。版本号维持 1.0.139（148）。
- 固定清单：1 现场/来源/实际目标；2 完整接入；3 定向与项目验证；4 证据/本地交付。最终结果见本目录 `VALIDATION.md`。

## 生效链与实际目标

`FakeScanCameraSettings` → 标准 `ConfigSchema`/统一配置持久化与备份 → 宿主配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` 真实绑定 → 工作线程 `FakeScanCameraFeature.install` → `FeatureContext.capability(DEX)` → 双锚点精确多方法查询 → 原签名过滤 → `FeatureContext.modify` → 两组来源参数改写 → 宿主执行一次。无需相机权限增补、登录账号依赖或额外宿主状态。

微信 8.0.78（3180），输入 APK 为 `/sdcard/Download/Operit/wechat-research/wechat-8.0.78-3180.apk`（280614450 B）。按 DexSQL 查询双锚点及调用者 → JADX 单类 → Smali 核对，真实目标为 public、非 static、实例 void 方法：

```text
Lv74/v;->g(Landroid/app/Activity;Ljava/lang/String;IIILjava/lang/String;IILf74/d;Lcom/tencent/mm/plugin/scanner/view/s;Landroid/os/Bundle;ZIZLcom/tencent/qbar/ScanIdentifyReportInfo;Lpc5/kc0;)V
```

`classes16.dex`，此前数据集 file_id=7/method_idx=60337；分析输出保存在 `/tmp/nice-fake-scan-20261205/`。Smali `.registers 47`，receiver=v30、source=v34、scene=v35，对应零基参数索引 3/4；source 写入实例字段 e。调用者为外部扫码事件 `ExternRequestDealQBarStrHandler$2.callback(IEvent)`、`f74.c.d(long,Bundle)` 和 `v74.v.h(...)`。识别后只更换来源与 getA8Key 场景，解析和业务继续原生处理。

Nice 不复用旧 prefs、DexReady 调度、HookRegistry 或 API82；其控制线程/共享 DEX 域/原生 API102 会话承担定位和所有权。来源按全部精确匹配方法安装；本轮保留这一语义，沿用 Nice 单次 16 候选准入，超限明确失败，不因现有唯一查询接口而只装一个方法。

## 预算与持有

以下是准入声明，不能当作微信 RAM 实测；全部旧功能额度及总上限不变。`FeatureResourcePlan` 从定义生成新分区。

| 类别 | 原申报总额 | 本轮增量 | 新申报总额 | 现有全局上限 |
| --- | ---: | ---: | ---: | ---: |
| 独占修改 | 469 | 16 | 485 | 4096 |
| 通用句柄 | 1227 | 17 | 1244 | 8192 |
| 转交句柄 | 475 | 1 | 476 | 8192 |
| 能力租约 | 59 | 1 | 60 | 1024 |
| observe / after / scoped | 32 / 242 / 6 | 0 | 32 / 242 / 6 | 4096 / 1024 / 1024 |
| 任务 | 142 | 0 | 142 | 2048 |
| 缓存条数 | 22455 | 0 | 22455 | 65536 |
| 缓存权重 B | 659456000 | 0 | 659456000 | 659488768 |

正常 3180 为 1 目标 + 1 租约（2 通用/1 转交）；支持路径峰值 16 目标 + 1 租约（17 通用）。无任务、业务缓存及图片，因此不存在为新功能分配缓存或扩全局上限的依据。租约由 FeatureContext 登记，Hook 由统一修改管理器独占；部分安装失败按会话回滚，不持有旧来源对象。失败卸载的修改句柄继续保留额度，待控制事件重试；失效回调只执行宿主。

DEX 域每次打开 native bridge 为单工作线程，每个 source 查询结束关闭；域缓存总计仍最多 128 描述符/失败条目，而不是 128×16 描述符，未扩大内存准入边界。跨 source 去重，并分别验证旧唯一查询拒绝歧义、缓存容量、关闭竞争和工作线程限制。缓存无界面/二维码/账号对象，最后租约关闭清空。没有私有线程、日志内容、周期唤醒或每次扫码扫描。热回调仅参数数量、两个 Number、两组整型判断及至多两次写入；不读配置文件、不反射查找、不派发任务。共用 API102 修改分发器每次调用仍会分配两个最多16元素的参数数组及一个调用包装对象；本功能未另建每事件对象，实际耗时/分配/GC待实机测量。

## 独立性与公共依赖

全 runtime 对 QBar 双锚点和实际 `v74.v.g` 的关联搜索未发现其他业务所有者；跨修改/观察/后置/作用域入口检查未发现同目标注册，未新增共享白名单。调用者链不被其他现有功能接管；不写其他功能配置、账户、数据库、缓存或去重状态。

公共 DEX 直接使用方逐项核查：消息定位 MessageTargets、资料页 ProfileTargets、筛子猜拳 GameEmojiHost、四页沉浸 ImmersiveServices、余额 BalanceTargets、首页侧屏 PanelServices、浮窗输入框 FloatingChatFooter、浮窗标题 FloatingHeaderTargets、自定义头像 AvatarTargets、左划引用 SwipeTargets、自定义通知 CustomNotificationTargets、实名尾字 GroupRealNameTailServices、首页底栏 HomeBarTargets，以及新增扫码。原构造器的 `exactAnchors=false/anyParameters=false`，旧字符串匹配/签名校验/单结果歧义拒绝不变；旧 `locate` 缓存现在使用单元素列表，仍按一个描述符计费。全部直接消费者参与全量 SDK/API102/Compose 编译及现有项目/联合检查。

新专项另使用真实注册器、上下文、RuntimeServices、共享 DEX 管理器和真实筛子猜拳安装器，强制其走原有 DEX 备用分支，与扫码覆盖两种开启、两种关闭顺序各 20 次（合计 80 次）。校验选定骰子结果仍写入、扫码规则不变、关闭一方保留另一方租约/Hook。宿主对象、DEX 查询结果后端和 API102 原生分发为显式替身，其他功能的全部真实原生备用路径没有因此完成实机验收。

## 验证与验收边界

源码、配置、主题、SDK 和 JVM 结果以 `VALIDATION.md` 与归档日志为准。首次前台项目检查被终端 60 秒上限中断，改为后台执行完整命令后通过；不是产品行为失败。Android/R8、真实 ART Hook/卸载/扫码、真实主题显示与触控、至少 60 分钟同设备关闭/单开/多开/反复启停的内存、GC、CPU 与帧耗时仍待验收。来源用户确认成功与本地替身通过都不代替 Nice 实机成功。
