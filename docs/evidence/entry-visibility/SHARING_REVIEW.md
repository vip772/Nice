# 隐藏条目：精确共享合同与关联回归

## 实现范围

本分工实现三条首页生命周期精确共享合同，以及隐藏条目对既有 ChatFooter attached 合同的接入。业务开关、原生过滤/恢复、设置 UI 和备份由主代理实现；本文仅记录共享资源管理、关联安装器及最小原生声明证据。

`entry_lifecycle_sharing` 的物理 Hook/适配器句柄分区均为 3，仅接受声明在以下类上的非 static、非 abstract、void 方法：

- `com.tencent.mm.ui.MoreTabUI.onActivityCreated(android.os.Bundle)`
- `com.tencent.mm.ui.MoreTabUI.onResume()`
- `com.tencent.mm.ui.conversation.MainUI.onResume()`

隐藏条目可使用修改订阅；四页沉浸仅以成功观察订阅三条方法，置顶分组仅以成功观察订阅 MainUI resume。RuntimeServices 的 `modify`、`exclusiveModification`、`after` 三个入口分别经过相应合同；成功观察保持只读。

既有 `floating_surface_sharing` 物理容量保持 3，新增 owner 仅能进入 `ChatFooter.onAttachedToWindow()`。原有标题栏、输入框、群统计、四页沉浸、快捷引用复读、输入提示六个消费者的既有修改/独占入口权限保持；未将原合同收窄成 after-only。

两个适配器内部为隐藏条目使用顺序 -1，使其原生调用前恢复、其他消费者完成后最终隐藏。其他 owner 沿用既有 `SharedChatBindings.order`，未改变全局排序、通用冲突检查或 observe/reserve 双向排斥，未增加全局 View Hook。

每个功能订阅独立计入自身句柄；共享物理 Hook/句柄计入适配器分区。关闭一方保留另一方，最后卸载失败保留物理计费和可重试债，失效回调不再执行。

## 最终当前 SDK 结果

依赖 SDK：`/tmp/nice-entry-visibility-sdk-20261201`。

| 检查 | 退出码 | 主要结果 |
| --- | --- | --- |
| [共享管理器检查脚本](/root/workspace/Nice/scripts/check_entry_lifecycle_sharing.py) | 0 | 重编当前 core、RuntimeServices 和顶层 Shared Java 共 120 份；33,410 断言、320 轮；全部六个 attached 直接消费者、双向启停/关闭、重装、独立计费/失败与精确合同 |
| [悬浮安装器检查脚本](/root/workspace/Nice/scripts/check_floating_install.py) 默认 all | 0 | 实际悬浮安装器 80 轮、68 个安装失败位置、207 个恢复案例；恢复 suite 80 场景；渲染/阴影各项全通过 |

命令：

```sh
python3 scripts/check_entry_lifecycle_sharing.py \
  --sdk /tmp/nice-entry-visibility-sdk-20261201 \
  --work /tmp/nice-entry-sharing-20261201-final
python3 scripts/check_floating_install.py \
  --sdk /tmp/nice-entry-visibility-sdk-20261201 \
  --work /tmp/nice-entry-floating-20261201
```

[共享管理器日志](/root/workspace/Nice/docs/evidence/entry-visibility/sharing-manager-current-sdk.log)、[管理器编译/检查结果](/root/workspace/Nice/docs/evidence/entry-visibility/sharing-manager-current-result.json)、[完整悬浮安装器日志](/root/workspace/Nice/docs/evidence/entry-visibility/floating-installers.log)、[悬浮输入清单](/root/workspace/Nice/docs/evidence/entry-visibility/floating-installers-inputs.json)、[汇总命令/退出码](/root/workspace/Nice/docs/evidence/entry-visibility/associated-result.json)均已保留。

另外，[既有悬浮运行时检查脚本](/root/workspace/Nice/scripts/check_floating_runtime.py)使用历史 SDK 中未变的依赖类型并重编受影响当前源码，退出 0：2,880 轮三 owner 布局交接、80 轮状态栏交接、全部六个共享直接消费者及恢复账本/失败重试等通过，见[结果与依赖边界](/root/workspace/Nice/docs/evidence/entry-visibility/floating-adapters.json)。该历史依赖检查未冒充最终当前 SDK 安装器结果。

## 首次夹具失败及更正

首次管理器检查编译成功、已完成 320 轮，但检查阶段退出 1：夹具错误地假定既有浮窗直接消费者均为 after-only，触发 `observer gained modifying path`，且异常分支未关闭该已准入 lease，伴随 `native hooks released` 清理断言。

更正的是夹具：保持并验证原浮窗合同的修改/独占 API 兼容性；新增 entry 合同中的既有观察者仍不可取得修改权限。无需为该错误变更生产合同。更正后的历史 SDK 运行及最终当前 SDK 运行均通过 33,410 条断言。

[首次失败完整日志](/root/workspace/Nice/docs/evidence/entry-visibility/sharing-manager-first-failure.log)、[首次退出码](/root/workspace/Nice/docs/evidence/entry-visibility/sharing-manager-first-result.json)、[更正后日志](/root/workspace/Nice/docs/evidence/entry-visibility/sharing-manager-corrected.log)保留原结果，未抹去失败。

## 原生声明证据

[host-3180.json](/root/workspace/Nice/docs/evidence/entry-visibility/host-3180.json)保存八个目标类的必要字段/方法声明，以及五个保留 DEX 的字节数与 SHA256；通过直接读取 class_data 取得，不执行原生代码，不复制完整 DEX。3180/8.0.78 是来源文档标签，本次未独立复核原始 APK 指纹、路径和包版本；该限制已写入证据。

## 预算与后续边界

隐藏条目的最终业务声明由主代理维护：六个独占修改目标，加三条新共享生命周期与一条既有 attached，共十个订阅；11 个通用句柄包含一个延后清理 owner；一个 owned 资源；0 after 槽；固定 128 KiB 弱状态账本。新增共享适配器有独立三物理/三句柄分区，未放大既有共享容量或全局缓存上限。准入声明不是进程 RAM 测量。

本次检查验证生产资源管理与实际悬浮安装器代码在显式 JVM native/API102/platform/host doubles 下的行为；不代替新业务渲染、Android/ART/R8、真实像素/触摸和长期性能验收。其余仅调整编译依赖的关联大套件未在本分工全部重跑，不作通过声明。未运行 Gradle/APK、手机操作或 CI 追踪，未暂存、提交或推送；来源仓库保持只读。

最终 all 检查已结束并收齐之后，主代理开始另外处理用户新报 `floating_home_bar` 关闭异常，涉及 capability wrapper 与异步清理透传。本文日志/输入清单对应该后续修复前的冻结快照；后续生产变化的编译/回归由主代理另行记录，本分工不将旧快照结果自动移作后续修复验收。
