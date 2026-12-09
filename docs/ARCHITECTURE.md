> 插件平台⑤（1.0.39/48）：host/isolated按插件分别管理；Broker连接故障不停止host插件，旧isolated进程仍计费至Binder死亡。最终接口、适配指南和集中验收边界见[交付索引](PLUGIN_PLATFORM_DELIVERY.md)。
> 插件平台③新增审核过的PluginData/Files/Http/Ui/Menus/Messages/Code，worker-only I/O、弱账号DB身份、两目标共享菜单、有界UI与只读Dex/JNI路径；规范与边界见[宿主API](PLUGIN_API.md)。
> 新增宿主/隔离混合插件方案见[固定清单](PLUGIN_PLATFORM_PLAN.md)。api=2/runtime=host不跨进程传输微信对象，旧隔离限制不适用于该显式模式。
# 架构

> 当前1.0.34补充：`app → runtime → core / script-engine`，app也直接使用core。runtime已承担微信注入及Nice的独立Broker/isolated服务；Compose只在app。微信端通过受管理Hook生成有界字符串快照，BeanShell仅在isolated服务执行，不能把解释器带入微信回调。插件全链、容量、关闭死亡追踪和验收边界见[脚本插件](SCRIPT_PLUGINS.md)。以下初版边界与缺口作为历史保留，当前功能接入以[API102规范](FEATURE_ONBOARDING.md)为准。

## 边界

`app → core ← runtime`。app 是独立 Material 3 设置应用；runtime 是未来微信注入侧。
runtime 已打包进 app，采用原生 libxposed API102 和受限 ContentProvider 配置通信。
即使未来共用 APK，也需检查注入入口实际类加载，避免加载设置 UI 和 Compose。

## 生命周期

目标状态：DISABLED → STARTING → ENABLED → STOPPING → DISABLED，失败回滚进入 FAILED。
每次开启使用新作用域和代际；关闭先拒绝新任务，再取消操作并清理资源。
当前 ResourceScope 只实现有界句柄登记、逆序释放、幂等关闭和迟到句柄立即释放。
句柄只登记一次；高频短任务需单独支持完成即移除的任务所有者，不能不断累积登记。
它不替代任务取消、功能状态机和异步代际检查。并发重复 close 可能在首次清理完成前返回，
上层状态转换必须串行执行。普通 Exception 隔离处理，VM Error 不吞掉。

## 配置与备份

SettingKey 声明类型、默认值、功能 ID、引入版本、校验和显式备份策略。
定义类型不是完整备份系统：注册中心唯一性、持久化、传输、备份格式和恢复事务尚待实现。
恢复需先验证完整内容、大小、路径及版本，迁移后原子应用，失败保持原配置。
敏感信息默认排除；附件路径受控，限制总量、防止路径穿越和解压炸弹。

## 宿主与性能

只作用于明确支持的微信包、进程和版本；识别失败安全停用对应功能。
主线程不执行阻塞工作；共享线程和 Hook 统一管理；队列、缓存及日志必须有界。
在 [冷启动专项](evidence/cold-start-dex-20261209/REVIEW.md) 中，已核验宿主的少数 DEX 查询复用静态候选；定位器仍验证候选，不匹配则使用原扫描器。
安全模式实际恢复路径需随注入框架验证，不能依赖简单异常捕获承诺避免宿主崩溃。

## 验收

源码、JVM 测试、Android/R8 构建、设备行为、长期内存分别记录。
固定设备和宿主版本，比较无模块、全关、单开、多开、反复开关及长期操作。
全关仍可能有注入开销；一次内存数值下降不能证明资源无泄漏。

第二项已落实状态机、任务所有者、配置持久化与备份等原计划能力；上文首版约束的历史缺口以 [STAGE2](STAGE2.md) 当前范围为准。
