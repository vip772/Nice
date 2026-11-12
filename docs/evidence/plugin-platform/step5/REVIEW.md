# 第⑤项：最终源码锁定与交付

版本 Nice 1.0.39（48）。基准dev/5b72ad3db8e03834d5616be030d5820d9cf46046；恢复时真实核对本地/远端同哈希、工作区干净、diff检查通过，重新读取附件、规范、固定清单、现有源码及证据。上一轮/tmp/nice_step5_fixture.py未执行；本项只提取经核对的测试声明，生产修改另行审查实施，不把原临时草稿当作完成证据。

## 最终补强

- PluginCode对原始DEX及Jar内classes.dex检查035/037/038/039/040版本、112字节头、文件大小、字节序、SHA-1和Adler32；明确拒绝041容器。不生成Android产物，也不把头部校验当ART字节码验证。私有只读缓存、4 loader、ELF/ABI和JNI调用者归属保持。
- PluginFiles显式拒绝绝对路径，包括指向私有根内部的绝对路径，使实现与相对路径接口一致。
- PluginMessages在CREATE_NEW打开发送副本后立即登记清理，复制期间检查关闭、interrupt和32 MiB增长上限；复制取消、发送拒绝/异常均删除自己创建的副本，已存在目标不覆盖也不误删；原生受理后归微信。新增宿主声明与3180留存签名对应，未向微信真实发消息。
- PluginUi三类平台Dialog在attach后复核active/closed，避免关闭竞态下仍show；监听安装失败不占额度。每Dialog仅一个释放任务，派发失败或dismiss异常保留未清理计费并允许显式重试，单个异常不阻止其余Dialog清理。
- 混合模式发现Broker失败影响全部state/触发整个功能重装。HostPluginRuntime现仅失败isolated路径，host继续状态与事件；活isolated worker仍占槽至Binder死亡。死亡状态串行处理，重连重置drained并等待新会话确认；没有新线程、轮询或Hook目标/预算扩张。
- API、架构与接入/兼容索引、pl脚本适配、备份范围、示例差异和一次性实机清单已整理在[最终交付](../../../PLUGIN_PLATFORM_DELIVERY.md)。运行日志只用合成数据，不含聊天附件原文/凭证。

## 最终有效验证

命令`python3 scripts/check_plugin_delivery.py`顺序执行以下七组，控制编译内存；[final/results.json](final/results.json)记录各命令/返回码及中断续跑来源（前六组未留逐组耗时，null如实保留）。全部退出0，625个非文档输入在检查前后SHA256一致，changedInputs为空，git diff --check退出0。SDK/API102是320个真实Java及21 Kotlin联合编译；Compose覆盖真实SettingsModel与全部app路由/UI，均无Gradle/APK/R8。

| 组/命令 | 结果与范围 |
| --- | --- |
| project：scripts/check_project.py | 0；core配置/备份/迁移/资源/插件目录等行为，XML/架构/原生API102守卫及依赖专项 |
| isolated-script：scripts/check_plugin_script.py | 0；真实旧解释器及不可合作循环的JVM进程退出边界，非Android进程验收 |
| examples：scripts/check_plugin_examples.py | 0；真实BeanShell执行三个交付脚本、记录API替身；实际SQL交SQLite验证群/时间/系统过滤/聚合/样本；辅助Java签名编译 |
| services：scripts/check_plugin_services.py | 0；生产host/isolated/owner/真实解释器/平台适配器，20轮生命周期/菜单、Hook宿主一次、HTTP/文件/DB、发送/Dex/UI失败路径，以及混合故障/重连；Android/Binder/host/loader为明确替身 |
| sdk：scripts/check_payment_joint_sdk.py | 0；320真实Java+21 Kotlin，SDK/API102，零生产类替代 |
| compose：scripts/check_payment_page_sdk.py | 0；真实app/runtime及Compose编译，保留既有参数命名warning，没有错误 |
| coexistence：scripts/check_balance_coexistence.py | 0；真实管理器和完整安装器的77个既有物理目标/80轮、两种开关顺序、独立关闭、预算拒绝、失败回滚/重试及原插件3目标20轮；native/host为替身 |

final/inputs-before.json与inputs-after.json记录625项输入；最终提交前再次核对当前文件等于该快照，见delivery-check.json。最终有效锁定后源码与测试未变，仅补充Markdown证据和进度。

## 开发期结果区别

services-preliminary.log是一次终端等待超时后中断的运行，仅有部分输出且无有效rc，不计通过。services-preliminary-v2.rc=0对应先补强的发送/Dex/UI版本；v3.rc=1是新混合测试把已选ID错误写成逗号字符串，统一配置合法格式应由ScriptPluginSettings.selection生成，未修改生产配置校验；修夹具后v4.rc=0。随后补重连新drained回归与最终源码锁定，首次七组运行保留在final-v1/，退出码均0，但提交前暂存检查发现新测试替身的10处末尾空行；清理格式并将runner的差异检查扩大为git diff HEAD --check后重新执行七组。重跑前六组均0，第七组被terminal_wait超时中断，保留delivery-run-v2.log和coexistence-interrupted.log；核对625输入仍一致后仅重跑第七组，由delivery-resume.log与results.json记录来源。最终有效整体验证以final/七组结果为准，未覆盖或删除历史失败。

## 兼容、外部条件与交付状态

[兼容记录](COMPATIBILITY.md)覆盖实际Hook目标、跨入口独占、36分区、与红包/收款/艾特/防撤回/余额的三条间接依赖及适用回归。代码和替身结论仅覆盖可审查范围；任意可信脚本的反射/SQL/JNI副作用不能自动隔离。

①至④已经中文提交推送。⑤以包含本文的统一中文提交、联网核对远端dev同哈希、干净工作区及差异检查通过为最终Git凭据，满足后源码5/5（100%）。本地七组7/7；本轮实机0/1，Android/R8、真实Binder/UID/隔离进程退出、菜单/数据库并发/页面/发送送达、ART/JNI/SELinux及至少60分钟同条件性能内存仍待验收。未运行Gradle、未构建APK、推送后不跟踪CI。插件页按钮精简、排序、删除、分享仍单独待办。