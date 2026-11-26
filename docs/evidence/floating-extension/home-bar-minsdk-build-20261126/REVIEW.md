# 首页悬浮底栏：Manifest 最低系统冲突修复

基准：`dev` / `52f3220cd611a8ba5fad86221c2606710016f966`。版本保持 Nice 1.0.121（130），最低系统保持 Android 8.1 / API 27。本轮接续用户“还是构建错误，仔细核查”的要求；源码、本地验证与完整 Android 构建分别记录。

## 原因与上轮核查缺口

用户提供的旧构建日志明确在 `:app:processReleaseMainManifest` 失败：app 的 minSdk 为 27，新玻璃库 `top.yukonga.miuix.kmp:miuix-blur-android:0.9.4-rc01` 的 Manifest 声明 minSdk 33。[最小失败日志](ci-manifest-failure.log)和[原日志哈希](ci-failure.json)来自已保留的上传日志，没有查询新版 CI。

此前 SDK 安装修复只处理了不存在的裸平台包名。手工 SDK 编译工具又只校验类型，漏查了 AAR Manifest／构建元数据，并且将普通 Compose BOM 错当固定版本、遗漏 Gradle module 中的依赖版本约束。源码类型检查通过因此不能证明 Manifest 合并或实际依赖仲裁通过；本轮同时补齐工具缺口。

## 修复范围

- app Manifest 仅对 `top.yukonga.miuix.kmp.blur` 声明 `tools:overrideLibrary`，不提高 Nice 的 minSdk，不豁免其他库。
- 四处玻璃绘制统一通过 `drawHomeBarBackdrop`。API 27～32 在调用库的着色器能力检测之前直接返回；保留来源 disabled 路径的内容与可选外层变换，不执行 effects／surface／highlight 回调。
- 原生 `RuntimeShader` 高光实现拆到 API 33 私有类，公共路径只接触 Modifier／关闭接口；SDK 条件、`@RequiresApi(33)` 和 `@DoNotInline` 工厂保留调用边界。API 33 以上的原始高光和玻璃算法不变。
- 手工依赖解析器补入普通 BOM 最低版本约束、晚到的 module 约束、KGP 默认 stdlib 请求、严格冲突及不支持版本范围的明确拒绝；只下载最终选中版本。此调整影响本地验证工具，未改 app 依赖声明或 CI 构建版本。
- 每次 SDK 定向编译前读取实际 AAR Manifest／aar-metadata，检查 minSdk、minCompileSdk 和最低 AGP。新增 3 条元数据、9 条解析器回归进入现有项目检查入口。

本轮没有新增 Hook、任务、线程、监听、持久配置、备份字段或图形资源。独立底栏的生命周期、关闭恢复及共享协议不变；资源声明仍为 34 条／136 MiB，全局图形／缓存声明上限仍为 234 MiB。这些是准入权重，非设备 RAM 实测。

## 最终本地验证

| 检查 | 结果与证据 |
| --- | --- |
| 与 AGP 9.1.1 配套的真实 ManifestMerger2，55 个 AAR 加 runtime | 旧 Manifest 退出 1，复现相同 API 27／33 错误；当前退出 0，合并后 minSdk 仍为 27。[旧失败](manifest/baseline.log)、[当前成功](manifest/current.log)、[合并结果](manifest/current-merged.xml)、[工具和命令收据](manifest/result.json) |
| 最终依赖图的全部生产源码 SDK37／API102／Kotlin／Compose 编译 | 768 项源码，Kotlin 与 javac 均退出 0；80 个 Android/JVM artifacts，锁另含 BOM，共 81 项。[编译收据](compile-result.json)、[编译日志](compile.log)、[源码输入](compile-inputs.json)、[依赖锁](compile-dependencies.json) |
| 55 个实际 AAR 的 Manifest／构建要求 | 仅玻璃库 minSdk 超过 27，按单库明确豁免；其他 SDK／AGP 要求满足当前配置。[要求清单](compile-android-requirements.json) |
| 新增库静态链接及重复类审查 | 五个新库共 7,941 类，精确常量池／成员继承查找未发现缺失类型或成员，重复类 0。[链接日志](audit/nice-readonly-linkage-scan.py.log)、[缺失类型](audit/precise-missing-types.json)、[缺失成员](audit/precise-missing-members.json) |
| API 27～33 兼容入口 | 7 项各退出 0；27～32 原 Modifier／可选变换保留，未执行效果回调或尝试加载拒绝的高版本入口；33 确认进入隔离边界。[收据](api/result.json) |
| 实际图形资源分配器／中央预算 | 边界拒绝、拒绝回滚、其他所有者隔离、未清理持续计费、重试与 20 次零残留通过；98 项输入与当前工作树一致。[日志](resources.log)、[输入](resources-inputs.json) |
| 旧解析器失败对照与当前回归 | 旧 `52f3220` 解析器在新增 9 项回归中 5 失败／3 错误，退出 1；当前 9 项通过，退出 0。[旧日志](resolver/resolver-old-negative-final.log)、[收据](resolver/resolver-regression-result-final.json) |
| 最终完整项目检查 | `python3 scripts/check_project.py` 退出 0；1,342 项生产／构建／验证输入在执行期间无漂移。[收据](project-result.json)、[日志](project.log)、[冻结输入](inputs-before.json) |

本次接续先逐项核对上轮 768 项源码、98 项资源回归及三项 Manifest 输入哈希，均与工作树一致，没有重跑已成功的完整编译。上轮项目日志虽然完整通过，但缺少可独立归档的进程退出码和冻结输入收据，因此仅对该入口补跑并保留完整返回码。所有已存文件的原始／规范化 SHA256 见[文件收据](file-receipts.json)；日志仅规范化行末空白及末尾空行，不改测试结论。

静态链接扫描以最终手工依赖图、SDK37 和 API102 为输入；跳过 Java/JDK 成员的兼容性判断，不能代替 R8 的活跃代码分析或低版本 ART。宽泛字符串扫描最初把泛型签名片段计为缺失类型，精确常量池／成员检查后为 0，两份记录都保留。两处资源同名均为协程库的内嵌 ProGuard 规则，未发现新库带入其他 Java 资源冲突。玻璃／着色器原 AAR 含 Java21 字节码，API JVM 验证使用隔离 Java21，不据此修改 CI 的 Java17 或声称已验证 D8/R8。

## 保留的验证失败

- 初次新依赖预取因 TLS 超时失败，最终锁按归档哈希验证后完成编译：[日志](attempts/dependency-network.log)。下载预填的归档路径与哈希另存[预填记录](mirror-prefill.json)，不把网络失败当源码失败。
- 真实清单合并驱动首轮重复设置 applicationId，下一轮手工 runtime 命名空间前缀未注册；分别移除重复驱动参数、注册 android 命名空间后，用同一真实合并器得到上表旧失败／当前成功：[首轮](attempts/manifest-driver-duplicate-id.log)、[命名空间轮](attempts/manifest-driver-namespace.log)。没有放宽预期的 API 冲突断言。
- API 测试首轮的隔离 Java21 缺安全配置，启动失败；补齐隔离运行时配置后七个系统版本全部通过：[启动失败](attempts/api-jre-config.log)。

## 复核与交付边界

固定清单为①现场与旧失败核实、②兼容及依赖复核、③证据整理与统一中文提交推送。①②已完成；③的提交结果以[交付记录](DELIVERY.md)及实际 Git 回读为准。

独立只读复核覆盖四处绘制入口、高光工厂、LayerBackdrop 和 Highlight/BloomStroke 的静态初始化，未发现额外确定阻断项。来源图层捕获仍使用 Compose GraphicsLayer；高版本原生着色器只在受 SDK 边界保护的效果路径创建。

本地未运行 Gradle、Lint、R8 或 APK 构建，未操作手机，也未追踪 CI。真实 Gradle 仲裁、完整 AGP／Lint／R8／APK 签名检查、API27～32 ART 类加载、API33 玻璃显示触摸和长期性能仍待验收。API33 JVM 项目只证明抵达刻意拒载的边界；API27～32 也未构造完整 Compose 底栏，不作为真实渲染成功证据。
