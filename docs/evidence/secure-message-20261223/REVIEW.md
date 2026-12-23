# 安全信息实现与交付审查

## 范围与基准

- 仓库 `/root/Nice-main`，分支 `dev`，基准 `3ba937ce31e2255ab01508abd23c4b634e87a0fa`。用户授权实现完成后统一中文提交推送。
- 中断及续接修改均保留，快照位于 `/storage/emulated/0/1-Nice备份/secure-message-20261223/`。
- 参考仓库 `/tmp/pl-dev-read.Sma9etcl` 的 `678d1bf` 保持只读。实现消息策略，不涉及加密。宿主证据来自既有 DexSQL／JADX 结果和 `/storage/emulated/0/Download/wechat8078_decoded` 的关键 Smali 合同复核；不将此前媒体调查当实机成功。
- 本轮不运行 Gradle、不构建 APK、不操作微信、不追踪 CI。版本号不调整。

## 完整运行链

`FeatureDefinitions` 七个默认关闭 Boolean／INCLUDE 配置 → ConfigStore／备份及配置通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures 真实安装器 → SECURE_MESSAGE 能力检查 → 3180 精确反射合同 → FeatureContext 修改／共享订阅 → 原生源构建、入库及媒体编码。页面、搜索、分类、已开启列表及返回路由使用同一功能定义。

两个主开关独立；子开关只属于发送主开关，不独立激活。所有配置由通用快照比较决定重装，没有忽略子开关变化的特殊分支。主开关关闭保留子项保存值。

## 3180 主进程目标

使用宿主 Application 的 ClassLoader；反射方法核对真实声明类、完整参数、返回类型及静态性，字段核对类型与实例性。以下为全部开启的 15 个物理目标，不是候选并集。

| 目标与签名 | 类型／阶段 | 计费与用途 |
| --- | --- | --- |
| `com.tencent.mm.storage.f9.Bb(e9,boolean):long` | 实例／前置 | 共享；发送选择标记、接收剥离 |
| `com.tencent.mm.storage.e9.r3(String):void` | 实例／前置 | 独占；源写入合并；源字段声明于 `im.c8.G:String` |
| `vu1.d1.a(e9):String` | 实例／成功返回 | 共享；在艾特合并完成后补策略 |
| `b41.ma.C(e9):boolean` | 静态／前置 | 独占；无视安全检查优先，自发表情丢源兜底次之 |
| `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,View,ContextMenuInfo):void` | 实例／同步作用域 | 共享；`ps.c():e9` 取消息，临时源／`s2:c9` 在 finally 恢复 |
| `oa0.d.invokeSuspend(Object):Object` | 实例／成功返回 | 独占；`f:ba0.a → d:w90.i0 → f:String` |
| `pc5.ot.op(int,Object[]):int` | 实例／编码前 | 独占；`i:String` |
| `com.tencent.mm.protobuf.e.computeSize():int` | 实例／前置 | 独占；仅实际类 `pc5.v27`，索引 9 对应协议字段 10 |
| `com.tencent.mm.protobuf.e.writeFields(zc6.f):void` | 实例／前置 | 独占；同一 PB3 字段，在长度计算与写入前一致处理 |
| `qi0.o3.a(s61.v2):String` | 静态／成功返回 | 独占；视频源 |
| `s61.q1.I(s61.v2):String` | 实例／成功返回 | 独占；视频源 |
| `pc5.h37.op(int,Object[]):int` | 实例／编码前 | 独占；`t:String` |
| `pc5.q76.op(int,Object[]):int` | 实例／编码前 | 独占；`p:String` |
| `pc5.kk0.op(int,Object[]):int` | 实例／编码前 | 共享；`p:String`，艾特绑定后补策略 |
| `c72.y.doScene(network.s,modelbase.u0):int` | 实例／前置 | 独占；`d:o → a:m → a:protobuf.f`，核对 `h27.e:LinkedList` 首项 `kk0.p` |

序列化只在操作 0／1 写入策略。PB3 非图片类型直接透传，不扫描对象树，不在回调反复定位成员。3220 无本功能的逐目标证据，保持拒绝；其他既有能力不变。

## 共享、独立性与异常

1. 入库链固定艾特外层 → 安全信息 → 脚本成功观察 → 原生。艾特替换／短路语义保持，脚本只观察真正成功的入库。
2. 源构建固定安全信息外层、艾特内层；安全策略在艾特处理结果之后合并。表情编码固定艾特外层、安全信息内层；避免待发表情艾特源覆盖策略。仅核实的两个精确源目标进入专用分区，其他管理入口仍维持独占检查。
3. 艾特表情原先按整个 MsgSource 字符串相等验证写入，会因独立策略节点误判失败。现按艾特名单校验并保留实际合并源，不减少艾特功能或改变收件名单。
4. 安全菜单作用域最内层，只在原生构建期间借用字段，其他菜单贡献者读取恢复后的消息。关闭只退订自己的份额；原生至多执行一次，原生异常不改写。
5. FeatureContext 拦截关闭后的迟到回调。部分安装失败逐项回滚；卸载失败保留句柄及物理目标额度，旧代未清理不允许重装绕过。模块回调失败沿现有管理器报告并透传原生，不重发已执行的原生操作。
6. 直接关联范围为艾特扩展、脚本入库观察、共享长按菜单全部贡献者及筛子猜拳的表情发送链。使用实际管理器／安装器与明确平台替身验证，不声称已覆盖微信真实 ART 组合。

## 预算

- 新功能 `FeatureBudget(11,15,0,0,0,0,0,0,0,0)`，代际资源槽 15。全部开启：11 独占 + 入库／源构建／表情编码／菜单 4 订阅 = 15 通用句柄。
- 新建 `message_source_sharing` 物理分区 2，分别承接源构建与表情编码；入库及菜单沿既有分区。共享物理句柄与功能订阅分开计费。
- 功能声明总修改 547 → 558、通用句柄 1388 → 1403；含适配器的修改分区 643 → 656（+13）、通用分区 1770 → 1787（+17）。既有功能预算未缩减。全局防误配上限不放宽。
- 缓存声明保持 941761672／941794440 B，余 32768 B；新功能缓存、任务、线程、队列、租约均为 0。上述是准入声明，不是设备 RAM 或性能测量。

## 配置兼容

新增 `secure_message.enabled/anti/text/image/video/link/emoji`，均 Boolean、默认 false、INCLUDE。沿当前 format 3 的未知字段保留协议，无数据库结构或附件变更。前版对照为真实 `3ba937ce31` 生产核心、ConfigStore 及备份代码；最低已发布兼容基线尚未建立，不承诺所有历史 APK 均可降级。覆盖新功能关闭、全部开启、主开关关闭但子项保留、仅无视开关开启，以及前版编辑旧设置后再次升级。结果见本目录回执。

## 验证与边界

命令、退出码及结果见 `results.json`。SDK 为全部 1154 个生产输入的真实 Android／API102／Compose 编译，输入漂移 0，不是 APK／R8 构建。专项使用真实策略、配置编码器、注册器、安全安装器、共享管理器和 RuntimeServices；宿主／Android／原生安装为替身。项目检查以 JDK17 完整执行。

目录补充检查首次定向 javac 缺少 FeatureContextChecks／GroupRealNameTailSettingChecks 夹具，退出 1，原输出见 `logs/catalog-incomplete.log`；改用与项目入口相同的完整 core 源集后，编译及四项测试全部退出 0，并修正测试输出中旧的功能总数文字，未放宽断言。此前记录的 JDK21 this-escape/Werror、低堆 Kotlin OOM／137、早期 XML、envelope／JSON 类路径问题和取消命令不计通过。仅将现存原始日志归档至固定备份的 `final-delivery/validation/`，不补造已不可取得的退出码或日志，也不将夹具／环境失败包装为宿主根因。

Android/R8、微信内实际 Hook／服务端传输、收发双方五种消息、无视开关对真实菜单及复制／转发的效果、覆盖安装／宿主通知与 60 分钟同条件帧耗时和内存均待用户实机验收。新增功能不计实机通过。最终提交、推送和远端 SHA 以固定备份的 Git 回执为准。
