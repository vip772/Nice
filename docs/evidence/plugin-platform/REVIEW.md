# 插件平台扩展交付证据

## 最终交付：1.0.39（48）

①d560cc3、②db2cbe4、③1da3a90/3138d61、④5b72ad3已推送并核对。⑤统一中文提交、远端dev同哈希、工作区干净和diff检查通过后源码交付5/5；最终七组检查7/7，625项非文档输入前后一致。新版实机0/1，Android/R8与长期性能仍待验收，未运行Gradle/APK、不跟踪CI。

- [交付索引、编写适配和集中实机验收](../../PLUGIN_PLATFORM_DELIVERY.md)
- [固定清单](../../PLUGIN_PLATFORM_PLAN.md)与[API 2](../../PLUGIN_API.md)
- [③能力/签名/资源证据](step3/REVIEW.md)
- [④群聊案例及Hook/Dex/JNI示例](step4/REVIEW.md)
- [⑤最终源码、失败路径和检查说明](step5/REVIEW.md)、[兼容记录](step5/COMPATIBILITY.md)
- [七组结果](step5/final/results.json)、[检查前输入](step5/final/inputs-before.json)、[检查后输入](step5/final/inputs-after.json)、[交付复核](step5/delivery-check.json)

以下为①②当时记录，旧计数和待办仅作历史快照，当前以以上最终交付为准。


## ①方案
基准ee280ed6，远端一致/干净现场，原群聊分析附件存在。d560cc3设计提交已推送dev并联网核实同哈希。

## ②宿主基础
1.0.36（45）。新增runtime=host/api=2显式模式，本地读取最多512KiB源码，不使用Binder传送大源码；isolated默认及原64KiB传输保持。目录总计2Mi字符。PluginOwner最多四个、单线程16排队/16延迟/64资源；动态独占Hook每插件8个，总32，平台固定消息共享仍只供事件。FeatureBudget增加32动态修改及可回收句柄空间，冲突策略不放宽。

FeatureContext.exclusiveModification -> ResourceScope可移除lease -> RuntimeServices.modifyExclusive -> API102。跨通用管理入口/其他插件均独占；不进入支付/DB共享。调用同步无IPC，tryLock拒绝解释器忙而不等待。Call线程与作用域校验；before/after/replace参数、结果、异常和宿主最多一次。合作限制不强制中断Java/JNI。关闭期间在途/清理失败仍计费。插件之间未共享业务变量。

四组最终检查见step2/final/{project,services,sdk,coexistence}.log和.rc，全部0。真实313 Java/21 Kotlin SDK/API102编译；20轮host所有者、100可移除lease、同步三阶段/宿主异常/执行后脚本失败不重复宿主；原四槽及死亡清理回归保持；六功能77物理目标、80组合重开和故障回归。NativeHook/Binder/Android调度为明确替身；不是实机验收。

失败诊断见step2/services-v4.log：Capabilities私有访问开关是ThreadLocal，初始化线程的false未作用于Hook线程，JVM试图开放Object.finalize时报InaccessibleObjectException。每调用线程首次关闭自动私有访问，私有反射由API显式句柄处理；修后最终回归通过。仅以JVM证据定位，不推断Android出现过该异常。早期project.log有并发写入留下的空洞；最终独立日志才是有效证据。

源码②以本项统一中文提交、远端dev同哈希及干净工作区为凭证计2/5。③至⑤未交付；Android/R8未执行；本轮实机0/1，长期内存/流畅度无测量。
