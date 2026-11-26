# 消息气泡：实现、资源与兼容审查

## 现场与授权
- Nice `/root/Nice`，实际分支 `dev`，HEAD `0d20f6b49872a2e24d86d4160b72675e6fdbddcf`。起始摘要曾因分支命令无输出怀疑 detached；本轮实际 `git symbolic-ref --short HEAD` 返回dev，不能把旧怀疑当现场事实。
- 保留历史首页文字颜色及气泡未提交代码、测试、证据；未reset／清理／覆盖原修改。来源 `/root/pl` HEAD `678d1bf887926c077eceacdd17f0989f3bd402dc`，本轮核对无改动，保持只读。
- 用户最新授权：连续完成、只报阶段进度、**不暂存、不提交、不推送**；不Gradle／本地APK、不操作手机／微信、不追踪CI。版本本地递增1.0.120(129)→1.0.121(130)，非已发布版本。
- 固定清单①前置核查②Nice实现③最终本地验证与交付，最终本地3/3；Android/R8、ART／真实显示和长期性能另列待验收，不算实机通过。

## 完整链与宿主依据
前置快照 [PREFLIGHT](PREFLIGHT.md)、`source-inventory.json`、`host-item-dexsql.txt`／`host-dispatch-dexsql.txt`／`host-item.smali.txt` 保留，不用其中“尚未实施”旧状态覆盖当前实现。
16字段统一配置及INCLUDE备份 → app `SettingsModel.importBubbleImage`／页面持有的OpenDocument → 有界worker流式暂存、摘要和图片校验 → ConfigStore／ConfigProvider通知 → HostRuntime.refresh／FeatureRegistry.apply → RuntimeFeatures绑定 `features.bubble.MessageBubbleFeature` → worker图片预准入／准备 → FeatureContext.modify(MessageTargets.item) → 主线程前恢复、宿主一次、成功后挂图 → 旧代先失效、主线程逐项比较恢复／失败保留。

宿主8.0.78(3180)、`com.tencent.mm`主进程、实际Application ClassLoader，实例public非抽象 `xl5.g.h(vv5.s0,vv5.c,int,int,boolean,java.util.List):void`（classes11）。调用通过vv5.r.h虚分发；JADX无法完整重建长方法时，使用smali核关键分支，不把反编译失败throw当宿主逻辑。不切换到full E0。MessageTargets既有精确合同及受限DEX备用维持，备用纳入1租约；未知版本／合同缺失／额度不足失败关闭，不能仅凭UI开关判断安装成功。无新增账号权限、网络、联系人或系统权限。

## 来源等价与适配边界
[来源最终审查](final/source-review.json)：源方法全部归入28项显式架构重命名后等价、18项所有权／有界化适配及8项旧入口替代。`check_message_bubble_leaf.py`另核14槽元组、4图片算法及完整Drawable（仅品牌名调整）。
- 来源分类、引用正文匹配、holder/clickArea/专用资源/主容器/默认资源优先级、方向及日夜同类回退保留。消息类型和排除聊天记录由生产回归验证，不扩任意卡片。
- 来源全局Store、主线程磁盘探测／解码、全局Activity结果Hook、无界缓存和无比较恢复替换为独立FeatureContext生命周期；不新增延时刷新、轮询或常驻线程。
- 普通图、compiled/raw NinePatch、32MiB／2048／200万像素、对比度4.5、亮度0.58、padding／alpha／filter／pressed行为保留。具体Android解码和真实像素未测。

## 预算与真实持有
最终从编译自冻结工作树的生产FeatureDefinitions/FeatureResourcePlan导出 [budget.json](final/budget.json)，不是手填沿用旧总额。声明为准入边界，非RAM实测。

| 类别 | 34功能原申报 | 气泡增量 | 35功能申报／总上限 |
| --- | ---: | ---: | --- |
| 修改目标 | 400 | 1 | 401／4096 |
| 通用句柄 | 1022 | 6 | 1028／8192 |
| 转交句柄 | 414 | 5 | 419／8192 |
| observe | 32 | 0 | 32／4096 |
| 工作任务 | 58 | 0 | 58／2048，仍复用既有共享worker，不新增线程 |
| 缓存条目 | 21757 | 2 | 21759／65536 |
| 缓存权重B | 106528768 | 134217728 | 240746496／241172480（230MiB） |
| 能力租约 | 42 | 1 | 43／1024 |
| after／scoped | 207／4 | 0／0 | 207／4，各总上限1024 |

### 必要容量依据与不削减旧能力
原全局上限102MiB仅余425984B，无法容纳14张独立最大源图片。已核相关消息文字、首页文字及莫奈分别保存不同对象的恢复义务，不以削减其账本／假定14图相同来凑额。相同内容引用在图片owner中去重；原生物理Hook复用共享适配器，无重复装Hook、无复制第二份全局图片Store。

图片封套120MiB：14×8MiB=112MiB稳态上界（每图实际像素payload≤8,000,000B），另8MiB覆盖顺序解码与raw边裁剪临时共存。末图裁剪时为13张已保留+原图+裁剪图，不是14张再加2张。owner检查allocationByteCount并拒绝超额结果，输入维度前置约束、不缩图；平台解码器自身native暂存不是此声明可完整测量的RAM，必须实机测量。恢复状态／弱索引／元数据及ColorStateList另8MiB；背景512、文本1024、状态列表32状态／64状态项、256行、每棵树2048节点／32深度、反射每类128／累计2048字段、各元数据表256类、嵌套16，超界拒绝而不驱逐旧恢复义务。

正常转交source、images、resources、renderer共4，备用租约+1为5；修改订阅+1使通用峰值6，两个延迟清理缓存包装纳入会话8槽。图片封套在首次附件I/O之前登记并加权准入；renderer状态也预登记。8主线程合并更新槽／1跨代清理槽经KeyedCallbacks计费，关闭先失效，取消不是实际退出，失败继续占用。没有业务工作任务、reaper线程、GC请求或定时轮询。

已发布位图绝不主动recycle：关闭释放owner强引用，Java Bitmap仍可达就保留120MiB封套计费；后续正常控制事件重试清债。未发布结果、解码取消／超额／crop失败显式回收。JVM测试用明确清除弱引用的替身模拟别名退出，不证明真实GC或native显示缓存时延；旧代未退出重开被阻止是保守边界，不声称即时释放。

### 附件、兼容及失败保留
归档／持久媒体64项／256MiB→78项／704MiB，依据旧容量加14×32MiB；通用单附件100MiB保持，气泡专用32MiB。采用流式8KiB块和逐图校验，不堆分配704MiB。来源无损保留需此持久边界，不能用只存引用或缩图取代。
`PaymentMediaStore`旧重载保持原上限及调用语义，新重载在发布前调用Validator；新增中断检查。引用收集全体直接消费者auto_redpacket／auto_transfer／home_extension／home_side_panel／four_page_immersive／message_bubble已查；恢复测试将相关字段与气泡14槽同时往返，跨slot相同引用去重。ZIP先校验集合、摘要和图片再发布，配置提交失败回滚新增文件；原始配置只新增气泡附件校验，不改变旧非气泡引用恢复语义，且气泡已存在文件也核摘要。
实际归档测试覆盖旧红包／首页五槽及迁移，新的ConfigStore测试覆盖旧消费者／14槽、损坏图／摘要／缺附件拒绝、AtomicFile失败回滚、并发恢复、原始格式保留、78/79项与单图／总量超限。最大字节预检使用稀疏文件长度，不声称实际704MiB写入压力／ZIP炸弹全矩阵已测；真实Android AtomicFile／SQLite、解码、重装恢复后的显示仍待验收。

## 独立性与共享影响
- `SharedChatBindings`仅为真实item目标增加气泡修改资格与固定顺序：message_details外层 → bubble → 宿主 → 成功观察；anti_recall／chat_time_style保留成功阶段，宿主异常原样传播且无成功应用。native最多一次；其他所有者／入口仍拒绝冲突。气泡专项覆盖全部直接item所有者的双启／双关闭各20轮；peer详情／撤回／时间回调为明确替身。消息SDK另执行真实详情／艾特／撤回／时间等安装器、full/item/payload与已有所有直接共享消费者、失败卸载计费／重试。不是所有业务实机排列组合。
- full E0的消息文字／艾特／快捷引用为间接关联：气泡运行专项覆盖真实消息文字80轮双序启停和嵌套full→item；消息SDK覆盖full三消费者六安装顺序、成功订阅、短路／异常和独立关闭。原生Hook／调用时序待ART验收。
- 背景使用既有MonetSurfaceHandoff.claimBackground/releaseBackground独立claim，未改该生产适配器／清其他claim；同窗其它背景、沉浸／悬浮资源不接管。真实Monet+气泡renderer80轮验证正常对照、两启两关顺序、原色捕获、保护／重绘、归还后莫奈重入，bind边界由反射调用生产applyDrawable，完整安装另由SDK气泡专项覆盖。
- `BubbleTextHandoff`只注册弱runtime和tag，不强持有Activity；消息文字capture前显式yield，messageStart/messageStop有限合并重算。两生产消费者都验证80轮，微信后写与他人保护标记不被清除。
- 历史首页文字／共享首页适配保留，最终在同一冻结输入重跑首页生产检查及真实Monet联合80轮；全局预算变化由项目检查的生产分区／容量守卫覆盖，不把缓存总和当所有功能同时启用性能保证。

## 允许本地检查与失败历史
12组唯一最终检查和精确命令见 [DELIVERY](DELIVERY.md)，`.rc=0`及日志在`final/`。冻结1351项非文档工作树输入，`inputs-after.json`为unchanged=true。不是只测已提交树，也不把此前不同代码时点通过当最终证据。

保留失败记录：
1. bubble-monet-1为平台替身缺接口编译失败；-2仅初始化断言；-3打印真实错误`Host service requires worker thread`，-4确认仅开worker仍因Looper首次在worker初始化失败；固定fixture UI线程初始化并在独立control worker安装后-6通过80轮。只修测试线程安排，生产worker保护和原断言未削弱；没有“工具连接中断导致此断言”的证据。
2. restore-1为既有测试缺MemberTitleConfigProtocol及图形Path重名；补真实协议编译和明确import。restore-3为Android SDK org.json桩排在实际JSON运行库前；-4修类路径后保留生产断言通过。不是放宽附件检查。
3. 最终message-sdk／payment-page-sdk首次被180秒工具超时打断，记录为interrupted而非0；第二次运行各自日志到达完成标记且`.rc=0`。等待工具返回超时不等于编译失败，已读回实际命令退出码与日志核实。

## 性能与验收边界
不在高频绑定读盘／解码／全量配置复制／每事件日志；缓存反射结果和缺项，树扫描有明确行内边界并复用单绑定扫描结果。仍存在按最大状态表／有界行树的扫描和对象分配，尚无设备耗时／分配／GC测量，不承诺零卡顿或内存收益。每事件目标应在同设备刷新率／温度／宿主版本下以关闭、单开、关联同开、反复启停测量，不将整帧预算全部给气泡。

Android/R8构建、真实libxposed/ART安装／卸载、BitmapFactory／NinePatch真实像素及padding触摸、微信动态重绑、窄屏／大字体、重装后完整恢复显示、至少60分钟内存／队列／CPU／帧耗时均待统一用户验收。本轮不操作设备，不要求每小项反复安装。源码／本地清单3/3不代表本版实机或整个Nice项目100%。