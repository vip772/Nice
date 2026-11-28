# 当前生产实现：定向只读审查

## 范围与结论

审查对象为本次工作树中的 EditMessageWriter、EditMessageRepository、EditMessageRuntime、ChatRecordStore；另只读核对 EditMessageDialog 的保存成功关闭分支，以检查原生焦点恢复的衔接。未修改这些文件。审查版本及每个文件的 SHA256 见 [生产输入快照](production-inputs.json)。该快照对应工作树内容，不把基准 HEAD 当作本轮修改已提交。

**本次重点范围未发现阻塞问题：实现正确复用了已核实的原生通知链，主消息只做一次 content-only CAS，没有为刷新再执行 Ic 或全行覆盖，也没有手工修改当前可见消息对象。**这是源码审查结论，不代替主代理的测试、SDK/API102 编译、R8/ART 或实际即时显示验收。

## 1. 单次 CAS 与并发保护

[EditMessageWriter](../../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageWriter.kt) 第 32–44 行：

- 写入前核对当前账户/数据库代际，并使用宿主 `f9.Za(talker)` 对应分表。
- `ContentValues` 只包含 `content`。
- WHERE 同时比较 `msgId、talker、type、isSend、msgSvrId、createTime、旧 content`；受影响行数不是 1 时返回失败，不发送成功通知。
- 主消息写入路径只有一次 `store.update`；没有调用 `f9.Ic` 二次写回，也没有把整个旧 e9 转成全行更新。

[EditMessageRepository](../../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageRepository.kt) 第 71–106、114–138、145–149、161–162 行：保存和恢复都先核对弹窗快照；真正写入统一经过 Writer。引用原消息级联和会话预览是独立原有业务，不是针对同一主消息为刷新追加的第二次全行写入。

## 2. Fresh 对象与精确原生通知

[EditMessageWriter](../../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageWriter.kt) 第 48–68 行：

- CAS 成功后按 `msgId + talker` 重新查询，不把已经打开弹窗时的旧对象用于通知。
- 通过 `new e9 + convertFrom(cursor)` 创建独立对象，再用其最新内容调用 `e9.b1(String)`；可见 holder 对象不被修改。
- 事件是已核实的 `new vn3.l0(talker,"update",fresh,0)`，随后调用 `qf5.s0.doNotify()` 与 `f9.Z0(event)`；Z0 的会话过滤、原生重查与 diff 链见 [静态合同](FINDINGS.md)。
- 在通知之前再次检查账户与数据库代际；所持 storage receiver 在相应检查之前取得，没有在账户检查之后才重新抓取通知接收者。
- `success` 和 `notified` 是独立结果；通知异常只报告错误并返回“已持久化、未确认通知”，不会重试已成功 CAS，也不会覆盖后来的原生更新。

## 3. Runtime 与弹窗焦点

[EditMessageRuntime](../../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageRuntime.kt) 第 30–33、142–191 行：Binding 只保留稳定消息身份和弱 Activity；打开时按 id/talker 读取消息，保存和恢复传入 `message.snapshot`。数据库工作在 feature worker 执行，结果经已有主线程队列交给弹窗，没有新增 UI Hook、轮询或延迟重刷。

[EditMessageDialog](../../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageDialog.kt) 第 80–90、118–120 行：持久化成功后正常 `close → dismiss`，能够衔接已核实的原生焦点恢复/更新重放；通知失败有单独提示。失败或快照冲突不会假报成功。这里只读了这段相关保存/关闭逻辑，不把 Dialog 全部视觉行为记为本次验收。

## 4. Store 访问边界

[ChatRecordStore](../../../../runtime/src/main/java/com/nice/mm/runtime/host/chatrecord/ChatRecordStore.kt) 第 25–37、75–80、99–106、113–120 行：数据库读写仅在 worker 上执行，检查 feature 活性、账户及数据库身份；消息定位带 talker，表名使用允许字符校验，值走参数绑定；Cursor 使用后关闭。当前方法仍使用现有受管理目录能力与数据库写桥，没有本次新增私有数据库连接。

## 待验证项

- 原生方法实际反射、权限、Hook 与当前账户生命周期在 ART 上的行为。
- 保存/恢复转账后当前聊天卡片真实更新，以及弹窗/输入法焦点时序。
- 通知失败提示、账户切换和并发外部更新的实机结果。
- SDK/JVM/边界回归以主代理本轮真实命令及记录为准；本子任务没有重跑构建或把文本检查当作行为回归。
- 不根据静态合同承诺毫秒级时延、零帧、长期性能或所有特殊业务会话均兼容。
