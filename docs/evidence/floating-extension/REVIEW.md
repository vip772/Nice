# 悬浮扩展本地集成与恢复审查

> 后续交付：用户已明确要求拉取远端并提交推送。下文保留原 1.0.110／fc95f8e 本地审查快照；已先快进至远端 1.0.115／1aa2544，再整合为 1.0.116（125），当前验证与提交交付以 [DELIVERY.md](DELIVERY.md) 为准。以下“仅本地保存／不提交推送”均为当时约束。

## 范围与基准

- 基准分支 `dev`，HEAD `fc95f8e2cad1676928bd2b51a0c9e1c487bf1521`；工作区已有本轮未提交的页面、配置、宿主定位、运行时和测试改动，未清理或覆盖这些改动。
- 版本 Nice 1.0.110（119）；微信 8.0.78（3180）主进程，沿宿主实际 ClassLoader 定位。
- 两个独立默认关闭功能：`floating_chat_header`／`floating_chat_footer`。14 项设置统一校验、持久化、备份及旧配置补默认值；父页、子页、搜索和已开启目录统一路由。
- 本轮仅本地保存；不暂存、提交、推送，不运行 Gradle、不构建 APK、不操作手机、不追踪 CI。

## 接续后修复

1. **标题栏定位参数**：工作线程定位器持有构造参数 `loader`，不再留下 Kotlin unresolved reference。检查完整 SDK/API102 源码而非仅编译页面。
2. **列表下边距共享释放**：以两个浮窗请求的最大值计算，不累加；释放失败保留确切 claim，重试不会误报完成，批量释放隔离单项失败。
3. **标题栏重挂恢复**：原父布局首次 `addView` 失败后保留 moved 状态，下一次关闭仍按原父、索引和 LayoutParams 身份恢复；不把自己的失败误认成宿主主动移除。
4. **输入面板关闭恢复**：保存原父、索引、ID、LayoutParams 与 AppPanel 原始高度／脏标志／子项几何，覆盖上置与下置、监听卸载失败和显式关闭重试。
5. **沉浸背景交接**：浮窗读取沉浸 marker 背后的逻辑原背景，关闭时仅重基线真实沉浸快照，不写穿仍存活的 marker；两层浮窗、空背景和宿主后写均按身份比较恢复。恢复背景附带的 padding 副作用由各边所有权隔离。
6. **系统布局标志**：新增 `WindowLayoutHandoff`，只协调 `LAYOUT_STABLE`／`LAYOUT_FULLSCREEN`／`LAYOUT_HIDE_NAVIGATION` 三个位。标题栏、输入框和沉浸共同持有，保留原生其他 UI 标志；释放一个不撤销其他活动所有者。每个 decor 最多三个弱 claim，无全局窗口表、Hook、任务或轮询。setter 写前／写后抛错都保留清理债务，写后回读避免把自己的部分写入误记成原生基线。
7. **透明状态栏**：新增 `WindowStatusBarHandoff`，仅协调标题栏与沉浸，最多两个弱 claim。修复等值透明写未登记、关闭任一功能覆盖另一方的问题；不扩大到输入框未改写的 Window 导航栏。宿主后写沿既有 `PhoneWindow.setStatusBarColor(int):void` 的 source-31 拦截记入原值，包括透明 `0`；协调器自己的最终恢复经写入深度识别后透传。不新增 PhoneWindow Hook。
8. **恢复失败保留真实 owner**：沉浸 `clearActivity`／`destroy` 在 `restoreState` 成功后才删除索引及 decor tag。setter 失败时原 HostState 仍由页面 tag 持有，可用同一清理路径重试，不让弱 claim 先于恢复消失。浮窗清理每 UI 轮最多 24 项，窗口最多 32，恢复失败不提前释放莫奈系统栏持有。

9. **通用属性的部分恢复**：真实 `FloatingMutationLedger` 新回归复现两层不同值时，顶层恢复 setter 写后抛错会在重试时误删下层记录。失败回读现在把实际写入仍归属本次清理 owner，保留原清理债务及下层原值；标量与背景引用均覆盖写前／写后失败和宿主后写。该结果证明共享适配器协议反例，未声称已复现具体微信主路径故障。
10. **安装器夹具合同**：夹具原先硬编码 `.enable`，生产定义是 `.enabled`，导致此前完整安装器检查未真正进入安装链。现直接读取 `FeatureDefinition.enabled().id()`；两个动画替身补齐真实 `AnimatorUpdateListener` 接口。不放宽生产配置或 DEX 合同校验，不把这些夹具失败记为生产配置／定位问题。

## Hook 协作与间接依赖

新增的专用共享仅接受下列精确实例方法，拒绝静态、抽象、其他所有者和未经审查的目标：

| 声明类与签名 | 允许所有者与语义 |
| --- | --- |
| `ChatFooter.onAttachedToWindow():void` | 标题栏、输入框修改包装；沉浸、快捷引用复读成功观察 |
| `ChattingUILayout.fitSystemWindows(Rect):boolean` | 标题栏、输入框修改包装 |
| `KeyboardLinearLayout.onLayout(boolean,int,int,int,int):void` | 标题栏修改包装、沉浸成功观察；按实际继承声明类匹配，不把 `ChattingUILayout` 当声明类 |

复用 `SharedChatBindings` 的单物理目标／所有者订阅语义，排序为标题栏外层、输入框内层，成功观察不准调用 `proceed`。宿主至多执行一次，原结果与原异常保持，失败宿主不通知成功变更；关闭后迟到回调透传，unhook 失败保留资源和额度。修改未绕过原有其他入口的独占检查。

关联功能及理由：

- **四页沉浸**：共享聊天挂载／布局目标，且写同一背景、布局位和状态栏；实际背景快照、setter 回调和系统栏 apply/restore 是本轮直接消费者。
- **快捷引用复读**：共享 ChatFooter 附着目标。专项管理器检查覆盖四 owner 的两个安装顺序、宿主异常、40 次启停及单独关闭。
- **莫奈取色**：背景与系统栏恢复期间暂停；最后一个持有者释放才重新刷新。清理失败仍暂停，刷新按 24 项批次执行。
- **消息详情与既有共享聊天消费者**：`SharedChatBindings` 是公共管理器；本轮完整项目、SDK与沉浸首聊／返回现有回归复核，原有精确触摸与行绑定语义不扩展。

安装器分别断言功能 owner 与全局通用句柄，避免将单 owner 数和全局数混用：

| 开启组合 | 物理目标 | 功能 owner 通用句柄 | 共享物理通用句柄 | 全局通用句柄 |
| --- | ---: | ---: | ---: | ---: |
| 仅标题栏 | 11 | 13 | 3 | 16 |
| 仅输入框 | 13 | 15 | 2 | 17 |
| 同开 | 22 | 28 | 3 | 31 |

共享物理句柄归 `floating_surface_sharing`，各功能订阅仍占自己的 owner 分区。上表已由本轮 [实际安装器回归](verification-release-20261125/floating-install.log) 的单开／同开断言确认，属于明确 JVM/API102 替身边界的实测，不是声明额度或 ART 安装计数。

## 验证入口与证据

最终冻结批次 [verification-release-20261125](verification-release-20261125/) 已完成，六组命令全部退出 0；[汇总](verification-release-20261125/summary.json) 为 `all_passed=true`、`inputs_unchanged=true`。1,238 项 Java/Kotlin/Python 及配置验证输入在批次前后 SHA256 完全一致；[检查前](verification-release-20261125/inputs-before.json)、[检查后](verification-release-20261125/inputs-after.json) 与单独记录生产源码及 SDK 依赖的 [编译指纹](verification-release-20261125/sdk-input-sha256.json) 均保留。批次由 [verify.py](verification-release-20261125/verify.py) 顺序执行。此前各目录保留原始失败／中断状态，不改写为通过。

| 检查 | 退出码 | 主要覆盖与原始日志 |
| --- | ---: | --- |
| SDK/API102＋沉浸联动 | 0 | [完整 core/runtime/script-engine 编译及四套联动](verification-release-20261125/sdk-immersive.log)；含 1,440 次三 owner 顺序组合、160 次实际 source-31 显式分发及清理失败二次恢复 |
| 浮窗运行时 | 0 | [共享目标、恢复账本、系统栏、padding](verification-release-20261125/floating-runtime.log)；含 2,880 次三 owner 协调器组合和本次两层恢复失败回归 |
| 实际安装器 | 0 | [80 次双顺序启停、68 个安装失败位置及 44 个恢复场景](verification-release-20261125/floating-install.log)，owner／共享／全局句柄独立断言 |
| Compose | 0 | [全部设置 UI／真实路由编译](verification-release-20261125/compose.log)，包含悬浮扩展父子页 |
| 原始 DEX 合同 | 0 | [15 个保留 DEX 的 24 个精确方法](verification-release-20261125/native.log)；[合同、字段／接口清单及原始指纹](verification-release-20261125/native-contracts.json) |
| 项目检查 | 0 | [36 套 core、资源／源码边界、宿主会话、群员头衔、莫奈及关联回归](verification-release-20261125/project-final.log) |

以上为本地源码与允许验证完成；提交推送按用户约束不执行。Android/R8、ART、真实显示／触摸及长期性能仍按下文待验收。

最终命令：

```sh
NICE_CHAT_WORK=<fresh-work> python3 -u scripts/check_immersive_first_chat.py
python3 -u scripts/check_floating_runtime.py --sdk <fresh-work>/sdk
python3 -u scripts/check_floating_install.py --sdk <fresh-work>/sdk --work <fresh-work>/install
python3 -u scripts/check_payment_page_sdk.py
python3 -u scripts/check_floating_native_contracts.py --output <evidence>/native-contracts.json
python3 -u scripts/check_project.py
```

- SDK 阶段联合编译当前 core/runtime/script-engine Java/Kotlin，无生产替代类。
- 行为阶段使用明确的 Android、宿主及 API102 JVM 替身。新增 PhoneWindow setter 替身显式调度**实际安装的** source-31 callback，验证参数变更、原生执行一次和最终恢复；不是声称 JVM 自动执行 ART Hook。
- DEX 合同检查重新读取本地保留的原始 3180 DEX，核对 24 个精确方法并记录相关类字段／接口及每个 DEX 的 SHA256；字段／接口清单为声明依据，不表示逐项断言其行为，也不是像素或运行结果。
- Compose 检查包含现有设置 UI 和全部真实路由；不启动 Gradle。

## 保留的失败与中断记录

- [verification-final-20261125](verification-final-20261125/) 只记录完整 SDK 编译通过，整组沉浸回归未留下退出码；不记为六组完成。
- [verification-complete-20261125](verification-complete-20261125/) 的 SDK／沉浸、浮窗运行时退出 0，安装器因夹具 `.enable` 错键退出 1，其余命令未执行；本批 1,238 项输入前后一致。
- [安装器合同夹具失败](attempts/installer-corrected.log) 是动画替身缺少真实接口；补齐声明后 [安装器专项](attempts/installer-contract-corrected.log) 已实际通过 80 次组合启停、68 个安装失败位置及 44 个恢复场景。
- [状态栏旧版失败对照](attempts/status-before.log) 及 [命令／SDK 指纹](attempts/status-before.result.json) 保留关闭一方覆盖另一方透明声明的断言失败。
- [两层恢复修复前](attempts/layered-restore-before.log) 在真实旧恢复实现上触发下层原值丢失断言，退出 1；[元数据](attempts/layered-restore-before.result.json) 保存该生产文件 SHA256。[修复后专项](attempts/layered-restore-after.log) 退出 0，覆盖标量／引用、写前／写后失败及宿主后写；最终批次再次运行相同回归。

## 验收边界

系统栏和通用属性采用所有权及读值比较恢复。沉浸 source-31 活动时可记录宿主透明 `0` 的等值写入；标题栏单开或沉浸先关闭后，未拦截的宿主等值写入无法仅靠回读归因，关闭仍按已有基线恢复。本轮不为此增加 PhoneWindow Hook，不宣称所有等值后写均可识别。

本地源码与 JVM/SDK 检查不等于 Android/R8、ART、实际像素与触摸验收。仍需用户在真实版本中复核两个子功能单开／同开、两种启停顺序、聊天重挂、置顶提示、键盘／表情／加号面板、独立聊天／会话盒子、横竖屏／大字体／系统栏，以及与莫奈／沉浸／详情／快捷引用的实际行为。至少 60 分钟同条件帧耗时、长帧、CPU、分配／GC、内存和线程趋势未测，不承诺零卡顿或量化收益。参考项目既有实机表现不转记为本次 Nice 移植成功。
