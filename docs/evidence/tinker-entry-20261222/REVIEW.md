# 微信 8.0.80 热更新后的 Nice 双入口

基于 `dev` 的 `177a39d6`，保留 Nice 1.0.139（148）。本次只调整宿主来源识别、DEX 定位和配置连接。原生设置项与加号菜单的业务实现、用户开关、离线授权和配置格式保持原样。

## 故障证据

定位版的两次微信主进程启动均记录 `code=3220`、`inventory=match`、`loader=extra_source`、`depth=0`、`index=0`、`tinker_at=extra_source`，档案为 `UNKNOWN`，随后出现 `SETTINGS_UNSUPPORTED`。原包清单匹配，最外层的 Tinker 加载源触发拒绝。`UNKNOWN` 缺少 `SETTINGS_ENTRY` 和 `QUICK_TERMINATE_MENU`。日志同时出现 Provider 查找失败、配置授权失败和系统阻止跨应用广播，未记录快捷入口已执行安装。两条故障链分别处理。

日志给出了 `DelegateLastClassLoader → PathClassLoader → BootClassLoader` 和补丁目录特征，未给出 `DexFile.getName()` 的完整结果。用户提供的 3220 原包在 `classes14.dex` 中同时包含 `tinker_classN.apk`、`DelegateLastClassLoader` 与 `Tinker.TinkerDexLoader` 标记。合并归档和父加载器布局依据腾讯 Tinker 的 `TinkerDexLoader`、`ShareConstants` 和 `NewClassLoaderInjector`。这能说明适配依据，设备当前实际使用的归档仍待确认。

## 生产变更

- 保留 [原 APK 逐项清单](../../HOST_COMPATIBILITY_MATRIX.md#2-档案识别范围)。3220 只额外接纳私有数据目录内的标准单层合并补丁。加载器、父级和各自元素数量必须符合约束。补丁文件须可读，归档内须有非空 `classes.dex`，拒绝空或重名的 DEX 项。校验范围限于加载来源和 ZIP 元数据，不验证补丁签名或具体业务实现。
- 运行时复核加载器、元素和文件路径、长度及修改时间。加载源变化使旧定位器失效。同大小、同修改时间的原地替换和运行中类重定义仍在覆盖范围外。
- 有补丁时跳过基础包冷启动候选表，查询依次扫描补丁与原包。只采纳实际定义加载器与扫描来源一致的候选，补丁覆盖的方法不能直接复用原包快速路径。一次仅持有一个 DexKit 桥，查完即关。来源上限仍为 32，定位缓存上限 128，每次查询最多 16 个候选。补丁环境冷查询可能增加扫描耗时。
- 常规入口先安装。未持有只读授权时，控制工作线程先向 Provider 发出 `connect`。Provider 校验调用 UID 仅对应微信，拒绝自调用和附加参数，使用 Nice 身份向固定微信包授予固定配置 URI 的只读权限，结束时恢复调用身份。旧版不支持握手或 Provider 不可见时保留有界有序广播。Nice 被覆盖更新时，非导出的接收器尝试恢复同一授权。未增加轮询、线程池、Hook 或业务资源额度。
- 两个通道均不可用时保留常规入口。用户从常规入口打开 Nice 后，现有 Activity 的连接流程可重新请求授权。快捷入口仍须通过授权、配置、独立开关、能力与实际安装检查。

## 本地验证

使用工作树、JDK 17、Android SDK 37、API 102 和 Compose 编译器。下表中的脚本位于 `scripts/`，通过 `python3 -B` 执行。`SDK` 指本轮新建的编译输出，`APK78` 与 `APK80` 指两版微信原包。`check_dpi_8080.py` 的工作目录需指定一个尚未创建的路径。

| 脚本及参数 | 结果 |
| --- | --- |
| `NICE_SDK_OUTPUT=$SDK python3 -B scripts/check_payment_page_sdk.py` | 0，1,138 个生产输入，交付前重新核对一致 |
| `check_host_build.py --host-apk $APK78 --host-8080-apk $APK80` | 0，真实清单、双入口能力、父子加载器、错误路径与归档、覆盖方法、缓存失效 |
| `check_cold_start_dex_index.py --sdk $SDK --host-apk $APK78 --host-8080-apk $APK80` | 0，每版五条查询，候选隔离与回退 |
| `check_config_connection.py` | 0，更新接收器、直连、拒绝、回退、单次回调 |
| `check_host_database_startup.py --suite all` | 0，授权生命周期、冷启动、80 次设置重连、80 组广播受限与快捷开关组合 |
| `check_settings_entry_late.py` | 0，两版共 5,097 项检查，位置、跳转、重开、失败回滚、迟到回调 |
| `NICE_TERMINATE_SDK_CLASSES=$SDK python3 -B scripts/check_quick_terminate.py` | 0，两版加号菜单、独立启停、容量、失败清理，3220 有 2,721 项断言 |
| `check_payment_restore_runtime.py` | 0，真实 Provider 身份恢复、拒绝非微信和多包 UID、损坏配置隔离、旧版读写往返 |
| `NICE_CLASSES_DIR=$SDK/runtime python3 -B scripts/check_group_leave_count_lifecycle.py` | 0，共用 Provider 调用及清理 |
| `check_dpi_8080.py --sdk $SDK --work $WORK --manifest` | 0，两版子进程授权、重连及身份失效 |
| `check_disable_hot_update.py --sdk-classes $SDK` 与 `check_fake_scan_camera.py --sdk-classes $SDK` | 均为 0，相关安装、独立启停及失败清理 |
| `check_project.py` | 0，包含离线授权、宿主版本边界、核心生命周期与功能注册检查 |
| `_JAVA_OPTIONS=-Xmx1024m python3 -B scripts/check_payment_installation_budget.py` | 0，安装、双向启停、容量和失败清理，转账完整重开 20 轮 |

安装预算脚本初次运行时 Kotlin 编译器的 512 MiB 堆耗尽。仅给测试进程设置 1 GiB 堆后，堆栈显示 Android 替身的 `PackageInfo.versionName` 缺失。补齐替身并按原断言重跑完整脚本通过。应用资源申报及上限没有调整。

## 实机待验收

这 14 组检查使用真实项目代码及两版原包清单，补丁 ZIP、Android 加载器、Binder、原生扫描器和业务回调包含测试替身。未在本地运行 Gradle、构建 APK 或操作微信。Android/R8、设备实际补丁归档、ColorOS 的包可见性与授权恢复、真实入口显示和长期性能均待验收。

1. 在保留微信数据及 Tinker 补丁的条件下覆盖安装本次 `dev` 包，完整重启微信。先查看首页＋菜单并收起，记录首次是否有 Nice。
2. 打开「我 → 设置 → Nice」，检查条目唯一、点击能进入根页、授权状态及配置连接正常。快捷设置原本关闭时应尊重已保存的选择。
3. 确认授权有效且快捷设置已开启后返回首页，再从「＋ → Nice」打开一次。关闭快捷设置仅应移除＋菜单项，常规入口仍可打开并重开快捷设置。
4. 若只在进入常规入口后恢复，记录冷启动与返回后的差别。若两个入口均缺失，保留对应启动日志，继续核实实际补丁布局和系统拦截。无需清理补丁或开启屏蔽热更新。
