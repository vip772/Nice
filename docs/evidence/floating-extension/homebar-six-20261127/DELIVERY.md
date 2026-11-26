# Nice 1.0.125（134）源码交付与剩余边界

## 结论

本轮第1–5项完成源码处理及适用本地检查，附带修复整组原生图标部分构建失败的回滚缺口。**第6项通讯录／发现滚动闪烁仍未确认根因、未闭环；不能将本轮提交表述为六项全部修好。** Android/R8、真实ART、UI像素／触摸和长期性能均没有本轮验收记录。

保留了所有历史未提交修改，未重置或清理工作树。基线为 `c373e2265fa01b87c26b9d8a24ed7d4e22e6a910`；远端核对时仍与该基线相同，无须拉取或覆盖适配。按用户最新统一提交推送要求进行源码收尾，实际提交及远端一致性由Git回读记录，绝不预填未发生的成功。

## 修改范围

- `FloatingHomeBarSettings`、`FloatingHomeBarPage`、`RetiredHomeBarSettings`及配置测试：移除重力高光／页面动画及兼容旧字段，11→9项。
- `HomeBarOwner`、`HomeBarTargets`、`HomeBarUi`：移除强制动画Hook、无用反射定位及配置参数；保留固定四页、成功观察和共享磨砂语义。无依据滚动阈值已撤回。
- `FloatingBottomBar`、`DampedDragAnimation`、`DragTargetUpdates`：move事件不新建动画job，容量1的每帧最新目标消费者，手势结束／取消／销毁有明确退出，保留回弹与长按。
- `ComposeHomeBar`、`HomeBarColorPolicy`：普通与无玻璃悬浮路径共用Monet颜色，原生图标显示按类别tint，关闭类别不覆盖原色。
- `NativeIconBitmaps`、runtime／resource fixtures：整组成功后转交所有权；后续tab失败、容量拒绝及临时swatch均能回滚；清理失败仍保留计费。
- 删除 `HomeBarDeviceTilt.kt`。版本、功能说明、README及验证证据同步更新。逐文件哈希见 `changed-source-files.json`。

## 最终验证

最终执行10条命令，真实返回码全部为0；其中7个验证脚本、预算报告编译／执行和差异检查，完整命令及耗时见 `results.json`。没有运行Gradle或构建APK。

| 检查 | 证据 | 边界 |
| --- | --- | --- |
| SDK／API102／Compose | `sdk.log`、`compile-result.json`、`compile-inputs.json`、`dependencies.json` | 788项生产源码输入，Kotlin／Java退出0；非Android/R8构建 |
| 生产owner／资源预算 | `runtime.log`、`runtime-inputs.json` | 真实生产owner／预算／分配器，宿主和平台方法体为显式JVM替身 |
| Compose挂载及关闭 | `mount.log` | 真实Recomposer与生产close；非ART／像素 |
| 完整项目及配置 | `project.log` | 包含旧配置迁移及资源守卫 |
| 拖动及颜色 | `drag-colors.log` | 生产通道10,000目标、20轮取消重启、挂起apply取消；生产颜色32组合；UI消费为静态断言 |
| Monet主题 | `monet.log` | 96,768组native-background／policy parity及snapshot等，不是底栏实机绘制 |
| 宿主合同 | `native.log`、`native-contracts.json` | 52成员合同、6份合同DEX与17个APK条目核对；只读、不操作微信 |
| 预算 | `budget.json` | 最终生产声明汇总；本轮未扩大预算 |
| 输入一致性 | `inputs-before.json`、`inputs-after.json` | 1359项非文档输入前后一致，针对工作树 |
| 差异格式 | `diff.log` | `git diff --check`退出0；收尾时再查一次 |

全局缓存声明383,352,832B，上限383,778,816B（366MiB），本轮两者均未调整。本功能仍为136MiB／34条，18修改目标／23通用句柄／3转交句柄／2能力租约／0后台任务槽；实际移除3个Hook订阅。声明不等于进程RAM或性能实测。

## 未闭环与集中实机验收

- **第6项：未定位。** 原始单行close异常不能证明闪烁因果，截图不能区分空捕获、后续覆盖或组合／清理竞态。没有以测试专用24px策略、吞异常、清空账本或放大额度交付假修复。
- 第3项拖动快滑、反向、松手／取消回弹、点击及长按：真实输入与性能待验收。
- 第4／5项：普通底栏与关闭玻璃分别核对日夜、原生／矢量图标、Monet总开关与类别开关、两种启停顺序。
- 核对重力高光和页面动画入口已删除，旧备份导入正常，四个固定原生页面及角标／双击／长按不回退。
- 与沉浸、置顶分组、悬浮标题栏／输入框同开、两种关闭顺序及至少60分钟同条件内存／CPU／GC／帧耗时：待验收。

本轮没有为了补证擅自进入微信或触发采集。Git推送只交付已实现源码、测试和明确的剩余问题，不把本地检查替代实机验收。最终HEAD、工作区及远端回读凭据写入用户固定备份与接续目录。