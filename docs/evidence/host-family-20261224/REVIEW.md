# 微信 8.0.78 / 8.0.80 基础版本与 Nice 入口

基于 `dev@7ac15b8f`，保持 Nice 1.0.139（148）。不修改语音播放逻辑、功能开关、配置格式或授权流程。

## 定位范围

原选择器除了版本码，还逐项比较 APK 长度、ZIP 条数、DEX 顺序、大小、CRC。Tinker 来源识别只对 3220 的指定元数据开放。运行期间身份失效后，主进程原先永久退役设置入口，目录和 DEX 工厂也捕获了初始身份。这些是可复核的拒绝条件；没有发现把用户所举两串小版本值写死的判断。[历史 3220 日志](../tinker-entry-20261222/REVIEW.md)只能证明那次出现过额外加载源，不能推出本次所有设备的直接原因。

## 实现和限制

- `NiceEntry` 进程分流不变。`HostFamilies` 完整匹配基础名及分隔的构建后缀（点、连字符、加号、下划线分段或括号内十六进制）。名字必须能识别，系统码须为正；8.0.79、8.0.780、8.0.800、已知代码或原包与另一家族冲突时拒绝。不读取内部小版本常量。保留实际版本名、系统码、更新时间与加载器证据；3180 / 3220 仍各自选择原 ABI，不做就近分派。
- 两版延用同一受限 Tinker 合并补丁布局。未核实来源、非私有目录、错父级、额外元素、多 split、空/损坏目录均拒绝。原有 32 个 DEX、65536 个 ZIP 项等上限不变。APK 目录元数据不是签名验证。无覆盖且清单、元数据均与原包相符才使用主进程冷启动索引；其余按实际来源查询，覆盖层先于基包，旧结果不可跨代使用。
- `HostCapabilityManifest.forHost` 区分基线已发布集合和家族候选。候选不发布为整个新构建已支持；业务上下文仅能尝试该项声明范围内的合同。原生设置项仍要通过实际类层次、字段和方法校验，独立于业务注册器。快捷设置仍要求开关、配置连接、授权、入口及菜单合同。关闭项保留配置。未尝试的候选为 `UNVERIFIED`，安装错误按所有者回滚；`ENABLED` 表示安装器成功，不证明后续回调或业务语义。
- 主进程在已有恢复、配置事件上复验身份。失效后退役传输与入口 Hook、关闭旧功能，待旧作用域和共享服务空闲再重新捕获，禁止同进程跨已识别家族切换。DEX 验证闭包固定属于创建它的代次。没有后台轮询或新增重试线程。若来源持续异常或旧代无法释放，不强行叠加新 Hook。子进程继续按原规则失效退出。
- 未新增业务目标、线程、缓存分区、配置或能力租约。申报前后均为：修改目标 558、句柄 1403、owned 521、观察 32、任务槽 152、缓存条目 23098 / 权重 941761672 B、能力租约 71、after 254、scoped 6。入口子作用域仍为 7；复用现有控制线程、服务和额度。未知清单走实际扫描可能增加首次查询成本，预算不是实测 RAM。

## 当前工作树验证

JDK 17，脚本位于 `scripts/`，用 `python3 -B` 执行。`SDK` 为本次新目录，`A78`、`A80` 为两份已知原包，`WORK` 为独立的测试输出位置。以下每条最终退出码均为 0。

| 命令或脚本 | 核实内容 |
| --- | --- |
| `NICE_SDK_OUTPUT=$SDK check_payment_page_sdk.py` | Android SDK 37、API102、Compose，1159 个输入，55 项 AAR，交付前复核输入一致 |
| `check_project.py` | 含宿主版本边界、离线授权、核心资源、生命周期、会话与真实绑定表 |
| `check_host_build.py --host-apk $A78 --host-8080-apk $A80` | 两份实际 ZIP 清单；模拟版本后缀、变更系统码和清单、错误家族/包、Tinker 来源及异常归档、元素替换、旧缓存拒绝 |
| `check_cold_start_dex_index.py --sdk $SDK --host-apk $A78 --host-8080-apk $A80` | 两版各五项查询；单个 CRC 变化仍认家族但必须走扫描器 |
| `check_host_admission.py --rows` | 基线 68/69、69/69，未知 0/69；候选按声明隔离、单项方法缺失及独立重试，业务安装器为替身 |
| `check_host_runtime_status.py`、`check_host_recovery_signals.py` | 生产控制器、旧代退出、入口重新安装、真实码上报、单项失败不影响快捷入口、生命周期恢复 |
| `check_settings_entry_late.py` | 5101 项检查，两版原生入口、家族候选、容量、回滚及迟到回调 |
| `NICE_TERMINATE_SDK_CLASSES=$SDK check_quick_terminate.py` | 两版加号菜单与独立开关，3220 共 2729 项断言 |
| `check_entry_lifecycle_sharing.py --sdk $SDK/runtime` | 37507 项共享管理器断言，双向启停、失败保留和释放 |
| `check_config_connection.py`、`check_host_database_startup.py --suite all` | 连接、授权、存储就绪、80 次设置重连及 80 组广播受限/快捷开关组合 |
| `check_disable_hot_update.py --sdk-classes $SDK` | 生产服务与安装器，旧租约阻止换代、拒绝无效来源和跨家族、新代重新解析、旧回调放行及失败隔离 |
| `check_dpi_8080.py --sdk $SDK --work $WORK --manifest`、`check_fake_scan_camera.py --sdk-classes $SDK` | 子进程身份失效退出，两版 DEX 合同和资源清理 |
| `check_voice_8080.py --sdk $SDK`、`check_payment_scene_types.py` | 原双版语音及独立数字 ABI 适配器 |
| `NICE_REALTAIL_SDK_CLASSES=$SDK/runtime check_real_name_tail.py --installation`（分别不带及带 `--modern`）、`NICE_GROUP_SDK=$SDK/runtime check_profile_extension_8080.py --manifest` | 实名尾字与资料页共享安装、故障清理；尾字用 `ANDROID_JAR` 指向 SDK 37 |
| `check_hot_update_compatibility.py --report history.json`、`check_config_compatibility.py --report config.json` | 原历史读取器 4/4 拒绝直接读新格式，非直接降级成功。升级/候选往返 4 项、显式转换往返 6 项、拒绝和保留 13 项通过 |

复核中修正独立适配器的编译依赖，家族选择未放入独立数字适配器。测试侧补齐语音配置替身、家族元数据、编译输入和正常卸载设置；快捷路由断言检查两个开关所在分支，而非要求其中一个永远是最后一项。3220 资料页合装夹具依据[既有原包证据](../profile-extension/8080-getter-repair/REVIEW.md)更正继承的 `lm.f2.a1()`，未改业务代码。初次项目检查超时、共享检查路径错误及夹具编译/断言失败均已修正后复验；保留本地过程回执。

## 实机待验收

本轮没有新的热更新原包或实际补丁运行样本。Android/dalvik、原生拦截和部分目标为测试替身；未执行 Gradle、APK、R8 或设备操作，不宣称任意补丁兼容。两版各保留热更新与设置，重启微信后先查首页「＋」快捷入口（开关开启时），再查「我 → 设置 → Nice」条目唯一且可进入。关闭快捷设置后普通入口应仍在；授权和已有业务配置应保留。若补丁在运行中生效，回前台检查无重复入口及旧回调。真实 ART、未见补丁布局、具体业务变化、冷启动成本、长期内存及帧耗时待实测。
