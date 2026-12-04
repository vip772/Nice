# DPI 启动故障设备证据摘要

## 来源与边界
用户报告：1.0.138（147）调节后微信进不去、一直退出。本轮手机界面由用户操作；助手仅只读查询已存在的系统退出记录、必要模块状态及密度字段，不启动、不强停、不点击微信，不写配置。原始精准字段输出仅保留在固定备份，不提交微信用户数据。

## 观察结果
- 首轮已核实：Android16/API36；Nice1.0.138/147；微信8.0.78/3180；Nice运行状态DPI ENABLED、快捷设置ENABLED，其余业务DISABLED。状态为ENABLED不证明页面能进入。
- 从模块私有配置只提取DPI字段：enabled=true（`01 01`），dpi=500（`02 00 00 01 f4`）。初次只读 `wm density` 返回物理600，未进行任何DPI写入。
- 系统用户0微信主进程连续16条自行退出，窗口为2026-12-05 06:39:48.029～06:39:55.596；全部 `reason=1 (EXIT_SELF), status=0`。其他用户150旧LOW_MEMORY等记录排除，不作本次归因。
- 第二次独立提取同一精确 `screenResolution_density_dpi` 键最近16处，offset7662～8142，数值编码按500／600交替，各8处；`02 f4 03`为长度2／varint500，`02 d8 04`为长度2／varint600。历史300及键名前缀匹配不当作当前值。没有导出完整MMKV或用户配置。
- 第二次 `wm density` 子命令出现 `Failure calling service window: Failed transaction (2147483646)`；同一批退出和精确键提取成功。该失败保留在备份原输出，**不将其当作密度600再次测量成功，也不认为该Binder失败是微信退出根因**。物理600依据首轮已成功读数。
- crash定向logcat和main/system日志没有有效异常堆栈；DropBox和tombstone仅旧记录；微信当日四份xweb记录为0B。没有Java/native崩溃栈或逐次退出的进程内调用栈，不编造StackOverflow或SIGSEGV。

## 与源码对应
Smali确认 `le5.f.l` 读取保存的该键，调用 `gk.u` 获取当前设备密度；不同则先保存新值，再转入 `re5.n.a` 监听，该监听调用 `System.exit(0)`。`gk.u`调用Display.getMetrics，而77506f4的DPI实现把这一设备输出改写成目标值。它是已证实的检查基准污染缺陷，与已观测600↔500记录、退出类型一致；没有声称已动态捕获每一次退出调用链。

固定备份：`/storage/emulated/0/1-Nice备份/dpi-startup-crash-20261205/device-density-exits.txt`；逆向原件见同目录归档。新版1.0.139/148实机没有测试结果，仍待用户复测。
