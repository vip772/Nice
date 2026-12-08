> **1.0.139（148）冷启动配置恢复**：首份配置尚未可用时也进入现有有界恢复；读取成功后数据库依赖独立等待，私有子进程缺少 Activity 时也可自动恢复。主／分身实机待验收，详见[冷启动配置审查](evidence/cold-configuration-startup-20261208/REVIEW.md)。下方为历史记录。

> 1.0.69（78）数据库就绪修复：账户存储／数据库／已知写句柄为空或账户未初始化时，完整回滚后显示WAITING；最多五次有界延迟通过现有控制队列重试，成功／停用／关闭取消，耗尽后等下一次页面恢复事件。真正的异常保持FAILED并带功能ID，不把等待宣称安装成功。旧版真实空字段行为对照失败、新版冷启动／分组恢复及最终十组允许检查通过；真实设备时序与性能待验收，见[本轮记录](evidence/database-startup/REVIEW.md)。以下保留历史。

# 1.0.12（21）启动顺序与撤回模板布局

基准：06afa97；用户确认上一轮验收成功。本轮用户要求占位符贴近文本框，并报告更新后首次微信启动约一分钟才生效。

## 已确认事实

旧 HostRuntime.start 在同一个控制任务中依次执行 SettingsEntry.install → initializeHost → register → refresh。SettingsEntry.install 同步加载微信设置类、DexMaker buildProxyClass、安装入口 Hook。任何入口耗时都会延迟全部业务功能，入口异常还会触发 runtime.start 关闭全部资源。源码未见固定60秒等待。Nice已有设置代理DEX文件缓存与进程内描述符缓存；当前注册的艾特及撤回功能使用已验证3180描述符，没有请求 HostDomains.DEX 的全量扫描。没有跨冷启动配置快照；首次配置读取需要唤起 Nice ContentProvider。

PL只读对照：ModuleEntry.handleLoadPackage 有首帧前早期Hook，Application.onCreate后启动初始化；initModule使用宿主ConfigStore和DexFinder。Nice的独立进程配置读取和串行入口准备不同，不能把PL速度仅归因于缓存。未修改PL。

已读取当前设备历史运行状态；包含多次loaded及无位置的历史feature.lifecycle错误，无法反推出首次冷启动各阶段时长。现存日志没有受控重启起点，不作为一分钟根因证明。

## 本轮修改

业务能力注册和refresh先执行，设置入口随后安装。设置入口失败独立报告，不关闭已安装业务功能；首次配置失败仍继续安装恢复入口。保持单个有界控制调度器，不新增线程或轮询，不在主线程等待。

首次成功加载状态增加startupMillis/configMillis/featureMillis，仅报告启动总耗时、配置IPC加解码耗时、功能应用耗时，不记录配置或聊天内容。启动起点为HostRuntime构造，不能涵盖此前框架注入耗时。已有64事件与64KiB限制保持，关闭日志时仅保存状态。未添加常规操作日志。

文本框与占位符组合到2dp间距的Column，避免外层12dp间距；正常输入时supportingText传null，消除空提示槽预留。保留按钮触控区域、中文单排及光标/自动保存行为。

## 验证和边界

核心检查、SDK/API102定向编译和Hook回归、日志持久化检查通过，证据见evidence/startup-order。Compose本轮仅静态检查；未运行Gradle或APK构建，Android/R8交由CI。

解除入口前置依赖是已完成代码修复；尚无新版冷启动耗时、配置Provider冷启动耗时或同条件PL对比，因此不能宣称一分钟根因已完全确认或已经秒生效。若新版仍慢，先使用新增三个加载耗时区分配置IPC与功能安装，不重复扩张猜测性缓存。设置入口自身仍在控制任务中执行，其生成期间后续配置刷新可能排队；首次业务安装已不等待它。实机验收还包括更新首次启动、再次重启、正常进入设置、配置恢复和占位符间距。
