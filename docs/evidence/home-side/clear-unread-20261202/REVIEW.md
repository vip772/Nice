# 首页侧屏“清空未读”故障修复审查

日期：2026-12-02。版本保持 Nice 1.0.136（145）。基准分支 `dev`，HEAD `8dc1f368a8f4fc7896da162e46fd59a9a7df79e1`，开始时工作区干净；旧源码负对照固定读取该 HEAD。pl 保持只读。

## 结论与日志范围

“清空未读”入口已经接通：快捷项写入 `shortcuts` 配置后由侧屏原生抽屉创建；点击进入 `HomeSidePanelPageLauncher.openShortcut`，再交给当前 `PanelServices` 的后台任务。用户日志中的三条 `feature.lifecycle.home_side_panel` 异常发生在 `PanelMarkRead.nativeStorage`，说明故障路径已进入这项业务；此前安装器和 UI 接线并非缺失。

附件共 5 行：第 1、2、5 行分别记录 `IllegalStateException @ PanelMarkRead.nativeStorage:219`，第 3 行是消息详情 NPE，第 4 行是配置授权 ISE。后两条没有与清未读的因果证据。日志时间是诊断接收时间，错误历史可跨会话并受全局限流和合并影响，三条不能当作三次点击的计数。`feature.lifecycle.*` 是功能错误上报的统一命名，也不能单独证明功能安装或卸载失败。

原日志没有故障包匹配源码／R8 mapping，宿主日志也只保留异常类型、直接 cause 类型和首个 Nice 栈帧，不记录任意异常消息或完整栈。因而 `nativeStorage:219` 不能直接映射到本轮前的源代码行。本轮旧 HEAD 负对照在明确的服务／存储分离夹具中复现了 `IllegalStateException: Native unread storage unavailable`，栈落在旧 `nativeStorage:123`、`clear:170`，并发生在 SQL 查询及任何未读写入之前。这与日志症状相符，但不能据此断言三条现场错误全部由 BFS 穷尽导致；原生反射调用也可能透传同类型异常。具体现场是未初始化、图不可达、遍历限额还是反射受限，无法唯一判定。

## 原生合同与修复

保留的微信 8.0.78（3180）Smali 证据位于 `/sdcard/Download/wechat8078_decoded`：

- `smali_classes11/gp0/j1.smali:647–689` 的 `v(Class):lp0.a` 从服务注册表取服务；`x():gp0.b0` 返回的是核心账户存储。
- `smali/tn3/c4.smali:1–6` 将 `tn3.c4` 声明为服务接口；`smali_classes8/com/tencent/mm/plugin/messenger/foundation/h2.smali:1–6,169–222` 显示 `h2` 实现该接口，`ej():l4` 从自身 volatile 字段返回会话存储，并在就绪时惰性创建它。
- `smali_classes8/com/tencent/mm/storage/l4.smali:2480–2801` 的 `b0(String):boolean` 是原生按会话标记已读入口；它维护会话未读字段并写库、发通知。会话不存在时也可能返回 true，不能把该返回值解释为更新行数。

旧版 `PanelMarkRead.nativeStorage()` 从 `gp0.j1.x()` 的账户存储对象图做最多 2048 节点的反射 BFS，寻找 `l4` 实例；这条图遍历没有调用 `h2.ej()`，不满足原生会话服务的取得／惰性创建合同。项目已有 [QuickReadOperation](../../../../runtime/src/main/java/com/nice/mm/runtime/host/quickread/QuickReadOperation.kt) 使用 `tn3.c4 → gp0.j1.v(Class) → h2.ej() → l4.b0(String)` 的相同合同，作为项目内交叉依据。

修复包含两部分：

1. [PanelMarkRead](../../../../runtime/src/main/java/com/nice/mm/runtime/host/sidepanel/PanelMarkRead.kt) 以精确 `MethodDescriptor` 解析注册服务、会话存储 getter 和 `l4.b0`，每次操作重新取服务及存储，不再扫描账户对象图或缓存宿主接收者。原有会话查询、提醒清理、语音内容标记、原生逐会话已读、通知取消和成功提示序列保持。
2. [PanelServices](../../../../runtime/src/main/java/com/nice/mm/runtime/host/sidepanel/PanelServices.kt) 以每代 owner 的 `AtomicBoolean` 合并重复点击；后台任务完成或失败时在 `finally` 释放状态。`PanelExecutor.tryExecute` 返回明确的受理结果，队列拒绝时复位并回报失败。[PageLauncher](../../../../runtime/src/main/java/com/nice/mm/runtime/host/sidepanel/HomeSidePanelPageLauncher.kt) 将清未读入口委托给当前 owner。旧全局标志可能在任务拒绝或关闭时被取消而永久占住；新 owner 不再继承旧代状态。

## 所有权与预算

清空未读是 `home_side_panel` 内的快捷项，不是新 FeatureDefinition 或 Hook。本修复没有增加 Hook、线程、队列、缓存、数据库目标或共享适配器，也未改配置、备份或全局预算。仍使用侧屏既有 `SharedTasks(2,16,1)` worker（最多 2 个运行线程、16 个本 owner 在途任务）及现有 writer；每代闩锁是 owner 自身的状态，不另开任务。未读表、提醒、语音字段及进程通知的业务副作用沿用原行为，未扩大作用范围。

## 验证

| 检查 | 结果 |
| --- | --- |
| `python3 -B scripts/check_side_panel_mark_read.py --sdk /tmp/nice-friend-direct-native-panels-sdk-final-r3-20261202/sdk --sdk-inputs /tmp/nice-friend-direct-native-panels-sdk-final-r3-20261202/inputs.json --work /tmp/nice-side-panel-mark-read-20261202` | 退出 0。三份当前 Kotlin 生产文件以真实 Android SDK 37 编译；SDK 输入核对后仅这三份源文件需要重编。实际 `PanelMarkRead`、`MessageStorage`、`HostReflection`、`MethodDescriptor` 在明确的 Android／微信／owner／DB 替身下执行；当前行为退出 0，固定旧 HEAD 负对照预期退出 1，并复现旧 `nativeStorage:123 → clear:170` 异常。 |
| `python3 -B scripts/check_side_panel_unread_lifecycle.py --work /tmp/nice-side-panel-unread-lifecycle-20261202` | 退出 0。提取当前 `requestClearUnread` 与完整 `PanelExecutor`，使用生产 `DeferredCleanup`、`SharedTasks`、`TaskOwner`；验证 16 槽拒绝后重试、排队取消仍计费、旧任务退出后新代启用、异常复位、8 个并发点击合并及 20 代循环。固定旧 HEAD 的拒绝和跨代取消负对照均按预期退出 1。 |
| `python3 scripts/check_project.py` | 退出 0；项目检查已通过。 |
| `git diff --check` | 退出 0。 |

回归脚本、编译回执、行为输出、两个旧版负对照及项目日志保存在本目录的 `native/`、`lifecycle/` 和 `checks/`；SDK 编译回执为 `checks/sdk-result.json`，项目检查回执为 `checks/project-result.json`。回归脚本为独立专项，尚未挂入 `check_project.py` 或 CI。

## 未验证边界

3180 Smali 是历史保留的静态证据，不证明当前安装 APK 或热补丁身份；没有本轮 ART 或真实微信数据库执行。回归中 Android 通知／Toast／Cursor、注册服务、`h2`／`l4`、目录数据库及 owner 上下文均由明确替身提供。结果不能证明真实 UI 点击、WCDB SQL、语音显示、系统通知、当前宿主安装身份或长期性能已验收。运行期服务暂不可用时仍通过功能错误通道报告，不会自动转换为安装期 WAITING 或重试。

没有运行 Gradle、构建 APK、操作手机或追踪 CI。版本保持 1.0.136（145）；实机修复效果待新版本验收。
