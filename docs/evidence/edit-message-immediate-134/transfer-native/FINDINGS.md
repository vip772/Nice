# 微信 3180 转账解析与当前聊天即时刷新：静态合同

## 范围、输入与结论边界

本目录只包含基于微信 8.0.78（3180）原 APK 的只读静态合同、必要小型摘录、输入哈希与实际命令结果；不是 ART、真实界面、真实转账或性能验收。未操作微信、未读取真实聊天数据库、未运行 Gradle/APK、未追踪 CI。没有归档完整宿主类、APK、DEX 或聊天数据。

原 APK 为 `微信8078.apk`，280614450 bytes，SHA256：

```text
41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba
```

[输入哈希](input-hashes.json) 包含全部 17 个 DEX 的大小、SHA256 以及与原 APK ZIP 条目的重新比较结果。最初保留目录只有 15 个 DEX；缺失 classes5/classes7 仅提取到独立临时目录，未放入仓库。实际合同位于 classes8/classes11/classes12 等原始 DEX。使用 JADX 1.5.6 与其自带 `com.android.tools.smali.dexlib2`；命令、返回码见 [命令记录](commands.json)。

## 1. 转账 binder 与 parser 内容键

接收侧 `com.tencent.mm.ui.chatting.viewitems.jd.n(h0,gk5.d,am5.d,String):void` 和发送侧 `ld.n` 都从 `am5.d.d:hn5.a` 的 `b:e9` 取得当前消息，再调用：

```text
e9.N1() → dx0.r.v(String):dx0.r → K0:String → 原生卡片绑定
```

`dx0.r.d(Map,r)` 把 `.msg.appmsg.wcpayinfo.feedesc` 解析到 `K0`。原生 binder 还包含 WalletQueryRemittanceStatusEvent、角色、状态及样式处理，不能用直接修改 TextView 代替真实刷新。

`dx0.r.K2:pk.j` 初始化容量为 100。`v` 以首个 `<` 起的规范化 XML 的 `hashCode` 查缓存；只有缓存对象的 `J2` 长度相同且与完整 XML 相等时才返回命中，否则重新解析并创建对象。**不是按 msgId 固定复用旧金额；同 msgId 的 XML 改变可原生重算，hash 碰撞也有完整内容比较。**

定位依据：[精确摘录](method-fragments.txt) 的 **P1–P4、B1–B2**；原始来源路径、文件哈希、行范围另列于 [摘录索引](excerpt-index.json)。无需因此清空全局 parser 缓存或添加常驻 UI Hook。

## 2. 原生通知、会话隔离与重查

已核对链路：

```text
f9.Z0(vn3.l0)
  → f9.u:qf5.v0.d(event)，接收后 u.c()
  → storage.g9 → vn3.h0.C(storage,event)
  → adapter.i.C：event.a == 当前聊天 talker
  → adapter.k.e1()
  → tm5.f0.d(ACTION_UPDATE,false)
  → tm5.a.a → 原生 Handler.post(ql5.t)
```

当前聊天 `ChattingUIFragment.L0`（doResume）置 `adapter.k.x1=true`，并通过 `f9.b1(listener,Looper.getMainLooper())` 注册监听；doPause 先置 false，再注销。载入锁开启时 `e1` 累计 `p1`；`tm5.a.c` 解锁时如仍有积压则再次提交 ACTION_UPDATE，而不是静默丢掉更新。

普通及搜索的 MVVM presenter 分支 `bm5.a.invoke` / `bm5.g.invoke` 在 ACTION_UPDATE（ordinal 2）中：底部新增数量不超过 48 时走 `bm5.o.l()`，否则走 `o.m()`；二者都重新查询当前时间窗口，非简单地重新绘制旧对象：

```text
bm5.o.l/m → bm5.i.d(talker,deleteTime,top,bottom)
  → f9.s4(talker,rangeStart,rangeEnd):Cursor
  → 每条 new e9(); convertFrom(cursor)
  → 清空源内存列表，再加入新查询结果
```

`f9.s4` 的新 WCDB ORM 与旧 SQL 分支均约束目标 talker 和 createTime 闭区间、升序；旧分支为 `SELECT * FROM ... WHERE <talker条件> AND createTime >= ... AND createTime <= ... ORDER BY createTime ASC`。这里只读取这些静态指令，没有执行查询或打开用户数据库。

依据：[精确摘录](method-fragments.txt) 的 **N1–N5、R1–R5**。支持主代理在单次 CAS 成功后复用原生通知，而不是再调用 Ic 无条件重写。

## 3. Fresh 数据、MVVM 内容差异与焦点队列

原生预处理 `ql5.d` 根据 fresh 消息重算 `e9.q2` 扩展信息；后续 `ql5.f → ql5.u` 将完成结果发送给主线程 `ql5.s`。可更新时，该 Handler 清空 `ql5.j.b`（初始化时传入的正是 `adapter.k.M`），逐条加入新结果 `q.k`，再回调 presenter、adapter 和 MVVM。

`adapter.k.i(Object)` 对源列表用 `am5.b.a(context,M)` 重建条目并交给 `MvvmList.A`。`am5.d.q → am5.e.a → im.c8.compareContent` 明确比较 `field_content`；其 DEX 0x9b/0x9d 读取新旧内容，0xa5 在不等时返回 false。因此，稳定 msgId 并不妨碍消息内容变化触发原生 diff。随后 binder 取得新 XML，parser 的内容键重新计算，静态显示链闭环。

若编辑弹窗暂时使聊天失焦，`ql5.s` 不强行修改界面，而置 `gk5.d.w=true` 并把 action 放入 `z` 队列。`gk5.d.Q(true)` 原生 setFocused 会去重、重放 pending action，经 `adapter.k.Z.d(action,false)` 重新更新。应正常关闭弹窗并让原生恢复焦点，不伪造焦点，也不叠加固定延时或轮询。

依据：[精确摘录](method-fragments.txt) 的 **U1–U2、D1–D2、F1–F2**。

## 4. 不采用的局部重绑方案

已找到 `ChatMsgNotifyEvent.g` 的 `a=msgId,b=talker,c=true` 分支：按当前列表稳定 msgId 找到条目，调用 `adapter.k.i(item) → MvvmList.G(...)`。但该分支不重新查库，只重绑当前对象；不先同步当前对象内容就不能独立解决本问题。本轮使用单次 CAS 与原生 Z0 通知，不需要该事件、手工修改当前 e9 或额外 UI Hook。

本目录仅归档实际采用链的必要摘录，未导出该备用分支的完整类或方法。

## 5. 源码建议与验收边界

- CAS 只修改 `content`，以消息身份和旧内容作比较条件；成功后不得为“刷新”再全行覆盖。
- 通知使用重新读取并 `convertFrom` 的独立消息，以及已核实的 `b1(String)`；不修改 visible holder 拥有的对象。
- 持久化成功与通知成功应分开报告；通知失败不能重试已成功的写入，更不能因此覆盖后来的原生更新。
- 本轮静态合同覆盖上述普通/搜索 MVVM 数据源和明确原生签名，不代表所有特殊业务会话或其他微信版本均已验证。
- “立即生效”在源码层面指保存成功后事件驱动的原生异步重查与焦点恢复，不是阻塞主线程，也不承诺未经实测的毫秒数、零帧或 ART 结果。

生产实现的本次只读核对另见 [只读审查](production-readonly-review.md)；该文件不是构建或实机通过证明。
