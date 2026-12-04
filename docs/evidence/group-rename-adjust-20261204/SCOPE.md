# 改名监控调整与无视撤回任务拒绝修复

用户确认 d26275b 上轮进退群监控验收成功；该确认不补填量化性能或本轮验收。

固定清单：1 现场与备份；2 pl完整运行链对照；3 改名监控设置/配置适配；4 anti_recall拒绝根因与实现；5 当前源码回归/预算复核；6 最终远端核对、适配、中文提交推送。

起点 Nice dev@d26275b86427e27c3515e8f8f75ed79ebcbf968c，pl dev@678d1bf887926c077eceacdd17f0989f3bd402dc（只读）。版本保持1.0.137/146；不Gradle、不APK、不操作微信、不追踪CI。完成后统一查看远端更新并整合提交推送。

改名运行条件：3180主进程/Application加载器、账号数据库及DIRECTORY准入；配置→HostRuntime.refresh→FeatureRegistry→GroupRenameMonitorServices，三后端六insert/update成功观察，资料URI经SharedGroupNoticeTargets隔离；成员预加载、15秒预热、10人批量抑制、5秒系统消息去重、绑定模板>群覆盖>全局、文本/@/卡片与300ms双发送间隔保持来源。不新增媒体模式、不照搬pl品牌或私有偏好。

设置差异：pl Part12的群管理含搜索/批删、模板绑定计数、固定底栏、变量插入；Nice旧页存在外层Page滚动内固定高度LazyColumn、仅文字变量说明、模板编辑/批量删除使用旧列表快照等。只补这条链，不改已验收进退群业务。

截图仅能确认RecallNotices.enqueue/loadRecords的RejectedExecutionException调用位置，不能唯一断定现场是容量还是关闭竞态。源码可核实：每通知单独提交、loadRecords再占1槽，而anti_recall任务声明4；四个通知占满时恢复任务必遭拒绝。仅在任务body finally清pending/恢复loading，已准入但尚未执行就取消的任务无法走finally。用真实TaskOwner/FeatureContext回归区分这些可达缺口，不以隐藏错误或增大任务容量交付。
