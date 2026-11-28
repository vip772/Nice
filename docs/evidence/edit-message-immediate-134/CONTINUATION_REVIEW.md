# 1.0.134 接续审查与验证边界

## 接续现场

本会话接续时，仓库为 `dev@a5311371d6d89f0fc508ecdc90711c2f7827adf2`，已有未提交的两项修复、夹具及原生证据；未丢弃、清理、重置或隐式暂存这些改动。联网 `git ls-remote origin refs/heads/dev` 返回相同 SHA，未执行不必要的拉取／合并。

本轮不运行 Gradle、不构建 APK、不操作手机／微信、不跟踪 CI。所有本地行为回归中的 Android／微信／SQL／监听者调度是明确替身，不能把可见对象与模拟数据库状态混同为实际持久化或像素结果。

## 独立审查来源

用户图片中的福利站、星驰谷歌、omni 对应 `gpt-6.1-sol` 查询均返回本会话不允许该提供商；没有成功启动这三条指定路线。随后实际启动了三个工具默认路线的回退子代理，**不是图片三家提供商的协作证明**：

- 编辑并发审查（c8fec915）：返回了备份交错、完整锁范围及异常影响行数的具体发现；工具曾报告执行中断，后续继续并返回了最终只读结论。主代理按实际当前源码核对并落实建议，不把中间审查中的旧行号／旧夹具描述当作最终代码状态。
- 底栏审查（1185128b）：完成，除只读核查外按主代理分工补强专属夹具、纠正文档方向；没有替主代理执行最终测试，也未扩大底栏生产功能。
- 验证／证据审查（de1e2f24）：完成，只读发现旧 SDK 输入漂移、缺失结果索引、旧源码审查快照及版本摘要滞后，建议最终重新定向编译。

最终是否通过，以[总结果](results.json)的实际命令、退出码和输入身份为准，不以子代理“未发现问题”代替测试。

## 新确认并闭环的源码边界

### 1. 完整原文所有权

[仓库入口](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageRepository.kt)的读取、保存和恢复统一进入[原文库](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/MessageOriginals.kt)的静态 worker 锁；消息快照读取、首次原文准入、CAS、引用级联、摘要和备份清理均处于同一操作边界。

防御的两种仓库层交错是：

1. A 新建首次原文 O，B 保存时看到 O 已存在；A 随后的 CAS 返回 0 后误删 O，导致已成功的 B 无恢复点。
2. R 已把正文恢复 O，但尚未删原文；S 保存 O→新内容时复用该原文，随后 R 的清理删除 S 的唯一恢复点。

[并发回归](../../../scripts/fixtures/chatrecord/EditMessageRepairChecks.java)使用同一会话下两个独立仓库／原文库实例，分别在 A 的 CAS 前、R 的成功 CAS 后暂停；核对后继操作受完整锁约束、正文结果正确、原文未误删且可真正恢复。正常单 runtime 菜单还有 `busy` 和旧代退出屏障；上述是仓库层边界回归，不冒充用户设备菜单已复现并发。

锁仅用于该功能的用户主动 worker 操作，未增加线程或任务槽。当前生产没有其他原文库调用者；原生通知不调用该仓库，未发现逆序获取该锁的生产链。真实磁盘锁竞争、宿主回调时序与长期性能仍待设备测量。

### 2. CAS 与通知结果

[Writer](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageWriter.kt)区分未调用 SQL、明确 0 行、调用后异常、非规范影响行数、已保存但未通知。仅明确无写入时可删除本次新建且内容仍匹配的原文；异常或 `-1 / >1` 影响行数保留恢复证据，不自动重试。后两种由显式异常计数替身验证，不宣称真实 WCDB 会返回这些值。

通知仍是已提交完整行的 fresh 解码、`b1` dirty 标记、`doNotify → Z0(update)`，无第二次 `Ic`／整行写入或全局 parser 缓存清理。正文 CAS 后的原生更新、原生锁／焦点／Looper 延后和辅助摘要各自保留语义。

### 3. 底栏只读当前状态

[底栏](../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarOwner.kt)在既有消费回调读取 live state，仅拖动、非零 dy 更新；相同列表持续拖动复用既有弱引用，避免每次 dy 重建引用。不改共享 Hook、预算、外观、挂载、惯性或分页行为。

补强夹具覆盖 visible/hidden × live idle/settling × dy 正负、零 dy、无先行 state、Pager 优先于冲突 Context、无归属列表、非首页 live dragging 及双窗隔离。方向按列表消费量定义：普通竖向手指上移产生正 dy，隐藏；反向显示；停止／惯性保持最后显隐。详情见[底栏审查](../homebar-auto-hide-134/REVIEW.md)。

底栏现有 Activity 回退并不等于“仅 attached/shown 的当前列表”；已脱离但同 Activity 的旧列表、原生回调内重入改变 state、真实触摸时序仍是设备待验边界，未无依据地更改回退业务。

## 历史证据不可替代最终输入

[transfer-native 原源码审查](transfer-native/production-readonly-review.md)及其哈希保留为当时只读快照；Writer、Repository、Store 后续确有变化，不能将该旧快照当作最终源码批准。其静态 DEX 合同没有因此失效。最终源码以本轮冻结清单及实际编译／行为检查为准。

所有历史失败日志保留，最终检查使用新输出目录；未通过删除断言、扩容或缩减原能力来消除错误。Android/R8、原生 ART、真实 WCDB／原文磁盘、当前卡片显示／焦点恢复时延以及至少 60 分钟同条件性能均未验收。
