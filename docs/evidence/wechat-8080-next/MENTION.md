# 艾特扩展双版本复验

微信 8.0.78（3180）与 8.0.80（3220）已通过正式能力清单的定向 JVM 检查。`mention_extension` 要求 `MENTION_EXTENSION`、`DEX`、`DIRECTORY` 和 `GAME_EMOJI_SEND`。缺少任一项及未知档案均拒绝安装。3220 没有 `LEGACY_CONTRACTS`。保留原配置、默认值和用户操作分支。所有账号、行、请求及收发操作均为合成数据，未操作微信或真实账户。

## 原生声明与调用关系

|用途|8078 / 3180|8080 / 3220|
|---|---|---|
|账户与消息存储|`gp0.j1.x/v`、`tn3.c4`、`lp0.a`、`h2.lj`|`zp0.j1.x/v`、`gp3.c4`、`eq0.a`、`h2.Oj`|
|分表、插入|`f9.Za`、`f9.Bb(e9,boolean)`|`g9.mb`、`g9.a(f9,boolean,boolean)`|
|消息源写入与读取|`e9.r3`、`G`、`vu1.d1.a`|`f9.r3`、`lm.d8.G`、`aw1.d1.a`|
|AppMsg 解析、发送与路由|`dx0.r.v`、`k0.M/U`|`xx0.r.v`、`k0.O/W`|
|普通输入任务与上下文|`component.pm/om`、`y3`、`tn3.f4`、`gk5.d`|`component.an/zm`、`z3`、`gp3.f4`、`wk5.d`|
|引用入口与对象|`ChatFooter.V0`、`L/e4`、`n5.c`、`ba.a`|`ChatFooter.Q0`、`N/A3`、`f5.c`、`ca.a`|
|菜单标签与容器|`viewitems.ps.c`、`kj5.i4`|`viewitems.ws.c`、`ak5.h4`|
|表情发送、请求与序列化|`b0.sj`、`c72.y`、`pc5.kk0.op/p`|`i82.h.Y`、`j82.y`、`gd5.el0.op/p`|
|完整绑定、消息来源|`adapter.k.E0(vv5.s0,int)`、`data → am5.d.d → hn5.a.b`|`adapter.k.C0(qw5.s0,int)`、`getItem(int) → W0 → f9`|
|头像绑定|`viewitems.b0.o(h0,gk5.d,String,e9)`|`viewitems.b0.o(h0,wk5.d,String,f9)`|

3220 离线调用关系确认 `k0.O` 使用 `W` 和 `g9.Zb`，`Zb` 再调用三参 `g9.a`。两版的菜单创建和点击分别沿用 `o0.a`、`r0.onMMMenuItemSelected`。3220 的 `NeatTextView`、`MMNeat7extView` 使用精确的 `b(CharSequence)` 和 `c(CharSequence,BufferType,Boolean)` 以及触摸入口。`setHint` 和无专属 setter 的 X2C 继承方法不在新增范围内。3180 保留原渲染路径。

表情选择复用游戏表情的重放令牌。3220 异步接管时立即返回 `true`，恢复后先执行原布尔入口。仅在原入口返回 `false` 时交给已有的原生后继。请求构造后沿 `d.a.a.e` 识别单条对象，序列化前只恢复该对象对应的消息源。

## 共享、预算和退出

- `message_insert_sharing` 只占一个物理目标。艾特外层在宿主插入前合并名单，插件内层只观察成功返回。两种注册顺序均验证 `艾特 → 原生 → 观察 → 返回`。外层直接返回或原生抛出异常均不会触发观察。两种关闭顺序都保留另一方的物理目标和行为，最后一个订阅退出后归零。
- 艾特独占修改声明由 19 调整为 18，另一个目标转入上述共享分区。全局上限不变。保持 36 通用句柄、33 owned、4 任务槽、64 缓存项和 1 MiB 缓存权重。全设置同开时，3180 实测 23 个物理目标、30 通用、7 owned，3220 为 22、29、7。物理数包括共享与观察目标，缓存权重并非进程内存测量。
- 3220 的 `mention_extension` 与 `swipe_quote` 只取得完整行绑定资格。分别拒绝艾特对 item 和 payload 的订阅，拒绝无资格的其他功能，既有三目标容量保持。菜单与游戏表情沿用独立的受控共享入口。

## 复验与边界

JDK 17，`SDK` 指向已通过校验的 SDK 编译输出，`MSG_FIXTURES` 为消息详情专项的外部 Java 替身目录，`W` 为独立工作目录。下面两组退出码均为 0。

```sh
flock /tmp/nice-next-jvm.lock python3 -B scripts/check_mention_8080.py --sdk "$SDK" --work "$W/mention7"
flock /tmp/nice-next-jvm.lock python3 -B scripts/check_message_details_8080.py --manifest --sdk-classes "$SDK" --message-fixtures "$MSG_FIXTURES" --work "$W/details3"
```

艾特专项定向重编 191 个 Java 输入，含当前核心定义、运行时、共享管理器、艾特和游戏表情安装器。两版复用同一份生产字节码。其余依赖来自既有 SDK 输出。Android、API 102 调用链、宿主原生方法、联系人目录、存储和 IPC 使用替身。正式复验未启用候选参数。

- 全体指令与隐藏文字分别只生成一条嵌套 AppMsg 记录，保留其他元数据，恢复名单和原生路由。无关文字透传。指定名单覆盖普通输入、原生引用、手动名单合并、菜单身份、保存和清空、账户替换、16 槽拒绝与复用、旧代任务、5 个故障点和卸载失败重试。
- 两个真实安装器覆盖游戏表情与艾特双序启停、关闭一方、异步选择和回放。检查普通、指定、全选、取消、成员离群、切换账户、499 人上限、队列拒绝和迟到回调。3220 分别模拟原入口接受和普通群聊后继。合成请求核对一次性匹配、序列化前恢复和无关对象隔离。
- 真实绑定回调核对群聊 `@成员` 的 `[0,3)` 高亮、离开绑定作用域、私聊复用、头像装饰、间距及监听恢复。提醒检查消息源优先级、处理中和排队去重、完成后重放、账户切换及持久记录去重。
- 消息详情专项复验 3180 的详情、艾特、防撤回等组合共 240 轮，3220 的详情与时间组合共 80 轮，并单独验证 3220 绑定资格及容量。此专项复用既有 SDK 的部分安装器。新版艾特安装器由前一项独立重编并运行。

早期失败均保留记录。旧详情替身的 `gp0.j1.v` 返回 `Object`，改为声明 `lp0.a` 和 `tn3.c4` 继承关系。候选首轮的新版表情节点残留旧类型并混用旧存储返回值，改为独立节点并拒绝调用旧存储。正式首轮的调用代理漏掉无参数 `proceed()`，补入原始参数且保留原生至多一次断言。新增请求用例首轮因辅助方法异常声明过宽而编译失败，收窄为 `ClassNotFoundException` 后双版完整复验通过。

共享插入使用真实 `RuntimeServices` 和脚本成功观察替身。该专项未执行插件自身的 `PlStoredMessageTap`、完整转发安装器组合或真实微信客户端。真实数据库、网络、显示与触摸、系统通知和原生回执均待实机核验。未运行全量 SDK、Android/R8、ART、Gradle、APK 构建或长期性能测试。
