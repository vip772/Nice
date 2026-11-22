# 莫奈状态区与置顶分组底层修复核对

## APK 依据

输入为 `/sdcard/微信/微信8078.apk`（对应用户指定的 `/storage/emulated/0/微信/微信8078.apk`），SHA-256：`41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。

DexSQL 证据保存在本目录：

- `status/DrawStatusBarFrameLayout.smali`：`DrawStatusBarFrameLayout.T(IZZ)` 将状态区背景写入字段 `i`，`dispatchDraw(Canvas)` 在 `h > 0`、静态开关 `v` 开启且 `n == false` 时用 `Paint` 绘制 `i`；同方法在 `n == true` 分支绘制前景字段 `m`。
- `status/EdgeToEdgeWrapperLayout.smali`：边到边包装继承 `DrawStatusBarFrameLayout`，先调用父类 `dispatchDraw`，再绘制自己的导航区域。
- `status/MMActivity-initSwipeBack-verified.smali`：微信 8.0.78/3180 的 `MMActivity.initSwipeBack()` 在状态栏修复路径创建 `DrawStatusBarFrameLayout`，边到边路径创建 `EdgeToEdgeWrapperLayout`。
- `status/profile-status-contracts.txt`：DexSQL 确认 `ContactInfoUI.onCreate` 调用 `MMActivity.customfixStatusbar(true)`，`ContactInfoUI.x7()` 设置状态栏策略；资料页因此进入上述原生状态包装链。
- `pinned/TaskBarContainer.smali`：`TaskBarContainer.y` 精确持有 `TaskBarBottomView`，由资源 ID `0x7f0a0478` 查找。
- `pinned/TaskBarBottomView-onDraw.smali`：底栏 `onDraw` 读取字段 `d`，写入自己的 `Paint` 后绘制路径/圆角矩形。
- `pinned/b0-v.smali` 与 `pinned/r0-run.smali`：原生滚动/刷新路径和 `r0.run()` 都调用 `TaskBarBottomView.setDrawColor(I)`，因此仅改一次初始化颜色会被宿主后续重写覆盖。
- `pinned/dexsql-pinned-contracts.txt`：字段、方法及 `TaskBarContainer.y`/`TaskBarBottomView.d` 类型合同。

## 修复

1. `MonetServices` 解析并校验 `DrawStatusBarFrameLayout`、`EdgeToEdgeWrapperLayout`、字段 `i/n/h/v` 及唯一实例方法 `T(IZZ)`。成功观察 `T` 后，把状态背景作为受管理的 `STATUS_BACKGROUND` native color 写入莫奈 `STATUS_BAR` 角色；仅处理已登记主窗口内、实际可见、背景模式且有效高度的实例。关闭、沉浸交接、宿主后写和失败路径均按当前值比较恢复，不覆盖后续宿主写入。边到边类只按已核实的直接父类接入，未知包装继续拒绝。
2. `GroupBarBackdrop` 只绑定 `TaskBarContainer.y` 指向且 ID 为 `0x7f0a0478` 的 `TaskBarBottomView`，由 `setDrawColor(I)` 的受管理修改入口把背景 alpha 清零；文字、图标和 Nice 自己的分组条不使用该透明化入口。两个会话可共同持有底栏，最后一个可见 owner 关闭后才比较恢复宿主最新颜色。宿主在滚动/刷新中重写颜色时再次清零；关闭或宿主自行改写后不覆盖非本功能值。
3. `GroupBarPalette` 对分组条自己的 surface、文字和选中色保留设置的透明度，并在启用莫奈主题时读取同一 `MonetUiTheme` 语义色，不再因 alpha 非 255 而完全跳过取色。

## 本地验证

- `python3 scripts/check_monet.py --coverage-only`：通过。包含新增普通状态包装、边到边子类、状态写入后重着色、前景模式、关闭恢复和既有莫奈资源/生命周期回归。该检查是 JVM Android/native double，不代表 ART 或实际像素。
- `python3 scripts/check_monet.py --window-only`：通过。窗口登记、ContextWrapper、跨窗口边界和关闭代际回归通过。
- `NICE_PINNED_SKIP_MESSAGE_MENU=1 python3 scripts/check_pinned_groups.py`：通过。生产 core/runtime SDK/API102 编译、置顶分组共享/数据库、20×冷启动等待、25×启停/配置、原生安装失败回滚、底栏两 owner／原生重写／比较恢复夹具均通过。消息菜单测试不属于本轮改动，未纳入本次隔离回归；完整不跳过命令仍会在该既有 suite 的 post-failure 断言处失败。
- 未运行 Gradle、未构建 APK、未操作手机 UI。

## 边界

JVM 替身、DexSQL 方法体和资源常量不替代真实 Android ART、微信实际窗口合成、实机截图像素和长期流畅度测量。微信版本限定为已核实的 8.0.78/3180；未知版本、WebView/AppBrand/Surface、未知自绘根和其他窗口继续保守不接入。
