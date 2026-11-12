# 插件平台扩展交付证据

## ①方案
基准ee280ed6，远端一致/干净现场，原群聊分析附件存在。d560cc3设计提交已推送dev并联网核实同哈希。

## ②宿主基础
1.0.36（45）。新增runtime=host/api=2显式模式，本地读取最多512KiB源码，不使用Binder传送大源码；isolated默认及原64KiB传输保持。目录总计2Mi字符。PluginOwner最多四个、单线程16排队/16延迟/64资源；动态独占Hook每插件8个，总32，平台固定消息共享仍只供事件。FeatureBudget增加32动态修改及可回收句柄空间，冲突策略不放宽。

FeatureContext.exclusiveModification -> ResourceScope可移除lease -> RuntimeServices.modifyExclusive -> API102。跨通用管理入口/其他插件均独占；不进入支付/DB共享。调用同步无IPC，tryLock拒绝解释器忙而不等待。Call线程与作用域校验；before/after/replace参数、结果、异常和宿主最多一次。合作限制不强制中断Java/JNI。关闭期间在途/清理失败仍计费。插件之间未共享业务变量。

四组最终检查见step2/final/{project,services,sdk,coexistence}.log和.rc，全部0。真实313 Java/21 Kotlin SDK/API102编译；20轮host所有者、100可移除lease、同步三阶段/宿主异常/执行后脚本失败不重复宿主；原四槽及死亡清理回归保持；六功能77物理目标、80组合重开和故障回归。NativeHook/Binder/Android调度为明确替身；不是实机验收。

失败诊断见step2/services-v4.log：Capabilities私有访问开关是ThreadLocal，初始化线程的false未作用于Hook线程，JVM试图开放Object.finalize时报InaccessibleObjectException。每调用线程首次关闭自动私有访问，私有反射由API显式句柄处理；修后最终回归通过。仅以JVM证据定位，不推断Android出现过该异常。早期project.log有并发写入留下的空洞；最终独立日志才是有效证据。

源码②以本项统一中文提交、远端dev同哈希及干净工作区为凭证计2/5。③至⑤未交付；Android/R8未执行；本轮实机0/1，长期内存/流畅度无测量。
