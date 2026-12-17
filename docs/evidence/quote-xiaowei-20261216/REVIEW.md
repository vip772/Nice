# 引用问小薇：实现与验证记录

2026-12-16，基于 `main@c974f7cf2416e5cc6fa1295e872c67b8ce8a7233`。Nice 保持 1.0.139／148。仅微信 8.0.80／3220；8.0.78／3180 不获本功能能力、不安装本功能 Hook，原有66项保留。

**源码已接入，最终冻结的1120个生产输入完整通过SDK/API102/Compose编译，输入漂移0。真实设备完整流程成功验证为0次。** 下列本地验证分别说明生产组件和替身边界，不能转记为真实服务端、ART、Binder、HWUI、R8 或长期性能验收。功能使用见[说明](../../QUOTE_XIAOWEI.md)。

完整交付后统一中文提交推送已获授权；实际完成以 Git 回执为准。未运行 Gradle、构建 APK、操作微信界面、读取真实账户聊天库、跟踪 CI 或下载构建产物。

## 实现范围

- 引用他人图片并发送 `#小薇 修改要求`，共享引用入口先保留完整要求，再仅把“小薇”交给原引用和指定艾特链。
- 固定触发账号、数据库与原会话，worker重读原消息并核对 localId/serverId/talker/type/direction/撤回标志。优先复制完成的宿主本地图；媒体存储有效且 M2 明确返回 null 才走同条消息的 CDN 描述。不可读、空路径和失效存储不是下载回退条件。
- [生产 Bridge](../../../runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiBridge.java)串联来源、原生会话、精确数据库结果、一次下载、自有文件复制与验图。宿主下载缓存只借用，不删除。
- [Session](../../../runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiSession.java)拥有一次 round 和专属 business/reuse/完整 instance key。Round getter 与完整 key getter 的 sid 必须一致，其他会话不能决定本次身份。最多8项早期 sid 标量候选，匹配后才发布 query/trace；同sid的空trace不覆盖已有trace，身份冲突失败。
- Nice对比窗显示实际来源和结果，左拖露更多改后、右拖露更多改前。真实 draw 返回后在主队列且窗口 resumed 才发送展示回执；创建、CONNECT、隐藏窗口不冒充展示。
- 结果 READY 需要完整图片卡、精确行身份、真实下载成功、自有文件复制和验图。READY 不意味着原生查询退出。
- 唯一手动发送按钮；账号、会话、操作、revision 与一次 dispatch 固定。Void返回、异常、超时不当作发送成功，不自动重试。真实 Finish 匹配 path/账号/talker/native request ID 后才结束文件占用。

## 接入、配置与独立共存

[设置](../../../core/src/main/java/com/nice/mm/core/feature/QuoteXiaoweiSettings.java)只有一个持久键 `quote_xiaowei.enabled`，默认关闭、BackupPolicy.INCLUDE。图片、要求、query与临时状态不注册为设置、不进入备份或诊断。

[FeatureDefinitions](../../../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java)、[RuntimeFeatures](../../../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java)、设置route／返回CHAT／搜索目录、Activity manifest 和 keep 均已接入。正式需求为 `DIRECTORY + QUOTE_XIAOWEI`；公开安装器在任何sender构造／own／hook前核能力及 V8080_3220 档案。

正式manifest结果：8078有69项能力，66 ALLOW／1 BLOCK；8080有69项能力，67 ALLOW／0 BLOCK；UNKNOWN无能力，0 ALLOW／67 BLOCK。被拒绝的新开关仍保留配置。详情见[兼容矩阵](../../HOST_COMPATIBILITY_MATRIX.md)。

引用共享仅允许 quote_xiaowei 与 mention_extension 的精确 ChatFooter 目标；3220 Q0 中本功能在外层，3180 V0 仍仅原艾特消费者。物理共享分区1与艾特独占18→17一一对应；艾特任务、缓存、功能及其他额度不削减。直接消费者双版本、两种安装／关闭顺序及foreign透传均有本地验证。

## 已核原生合同

原APK为 `/storage/emulated/0/1A-Nice修复日志/微信8080.apk`；DEX缓存为 `/tmp/nice-wechat8080-dexsql-20261214/cache.dxc2`。研究只读静态DEX/JADX/Smali/ARM64 ELF，未调用真实助手请求。

| 合同 | 依据及实现含义 |
| --- | --- |
| Java启动入口 | `j3.h(byte[])`，Type11 JSON含 `image_msg.file_id/file_aes_key/md5` 与 `cmd_list`；不设置未证明的schema tag4 presence。返回round不表示会话已创建。 |
| 异步启动 | native `1883054` 只校验、建round/map、创建 `1878930` worker；`1883f74..1883fa8` 当场返回。`188324c..18832c8` 的 round0/error1 发生map/worker之前，才可按明确拒绝回滚。 |
| 不能先cancel未Bind轮次 | worker先Prepare A3，再Ensure；Bind在 `187a994` 检查terminal。提前cancel可让text Bind直接跳过，而已建core无回滚；`1879df8`尾部没有Java退出收据。因而先保tail等待身份或真实失败C。 |
| 有界身份过渡 | A3、报告、start返回触发单key检查；getter暂空只等待。最多8次延迟50/100/200/400/800/1600/3200/6400ms跨越A3早于Bind，无新线程或业务重发。耗尽报错保charged；迟到真实事件仍可促使清理。 |
| canonical前置 | `uy.e3.onCreate`登记 `n8.a=h00.v.a`。实际DexSQL字段为 `n8.a:ZidlStubCreator`；缺失或foreign creator在native allocation前失败，不手调e3或抢全局注册。 |
| 专属Launch | `ZIDL__nzUsqdwB` A/B/C仅匹配专属business前缀、unsigned十进制后缀及绑定后的完整key；其他事件proceed。A3可能独立线程迟于失败C，见C后仍等自有A收据，避免提前卸hook后迟到打开Flutter。 |
| 展示确认 | 只有Nice真实展示后调用 `l2.h(key,revision)`。OnFinish本地committing就可能RequestPresent，不能把policy2当作不展示；自有请求由Nice接管展示回执。 |
| 精确结果 | `ZIDL_E4jAvA0rDGB.ZIDL_A(I[BJJIJ[B)V` 的query/trace与落库identity同源。存储路径 `t7.b("chatbot")/ChatBot/chatbot_message.sqlite3`；按 dialogueId+traceMsgid+direction0+type1 查询。 |
| 图片卡 | 下行Type_Image=1，17是MiniAppProgressText、11非下行图片；root tag3 images、tag12 extra，extra query/answer分别等于本次query／所选行svrid。首answerId不强等全部图片行。 |
| 下载 | `l0.b.a(url,fileId,aesKey,fileType,0L,k0)` 的JNI硬转具体 `uy.b(AtomicBoolean,String[],CountDownLatch)`；long恒0，不是取消句柄。只接一次真实终态，无await／waiter／重发，回调文件复制后使用。 |
| 观察器解绑 | D→`259009c`→`184a2b4`仅同队列Async入队；随后typed只读 `t0.e(r0)` 走 `2593930`→同入口。OWL dispatcher post无inline，零延迟任务按deadline+atomic seq排序并由单队列执行。Nil-service同线程回调不算fence。 |
| 原生释放 | 真实FIFO回执后只把唯一 `b3` phantom入宿主析构队列；正常destruct返回并host list.drop后确认observer释放。会话另等专属C且sid不活。D、析构、C各自不能代替其他条件。 |

下载终态发生在running-map移除、队列推进之后；Java回调之后仍有有限JNI尾，不能说CountDown是native最后一条指令。静态Pending在终态且本地callers退出后断开owner/consumer/native holder，避免迟到小JNI holder保活整桥；未知入场请求继续占额。

静态研究目录：[会话交接](</tmp/nice-xiaowei-execution-r2/HANDOFF.md>)、[图片交接](</tmp/nice-xiaowei-result-r2/HANDOFF.md>)、[资源交接](</tmp/nice-xiaowei-result-r2/BUDGET-BRIDGE-HANDOFF.md>)、[本轮身份与OWL证据](</tmp/nice-xiaowei-resume-lead-20261216/>)。这些临时研究文件不作为APK或实机验收。

## 资源与关闭

新增FeatureBudget为 `(6,11,4,0,4,2,6029312,1,0,0)`，scope14：Runtime、目录deferred租约、Bridge、Session四个owner；两个deferred cache wrapper、一个TaskOwner、一个shared quote订阅、六个Session hook。Session五常驻加一个临时readyForLifeCycle捕获，无额外constructor hook、worker、cache或DEX租约。

Runtime缓存256KiB，Bridge缓存5.5MiB（包含Store5MiB读库／CursorWindow权重），共5.75MiB／2项。Source反射metadata和sender在Runtime权重内，Store和两Download不重复申报独立cache。四任务槽覆盖Runtime.prepare、Bridge.advance、Store初读及CONNECT并发交接，实际退出前仍计费。

已定向审查旧bubble、avatar与语音等较大分区，未证明可安全挪出的重复额度；不能将不同图像、scratch或独立picker误作重复。未削减旧分区；新增真实owner额度与匹配总上限同时接入。当前全局声明 **937,567,368／937,600,136 B**，仍余32,768 B，均为准入权重而非RAM实测。

原图、结果各一份自有文件，各16MiB磁盘池。Bridge独立被scope关闭时也等sender.filesUnused，防止发送器仍读图时提前删除。外部child.cleanupComplete／filesUnused读取均在Bridge monitor之外，Session查询main队列也在Session monitor之外；避免错误回调反向持锁。

Nice进程单窗口owner，1 decoder+1等待任务，最多2只读PFD，两预览各≤2MP／8MiB，native decode、未投递像素、显示引用未退出前不打开新owner。编码图不整体读入RAM、不另落盘。未知下载／会话／发送、清理失败和已入场worker均保留原预算，不假释放或绕过重开。

## 验证回执

| 检查 | 结果 | 实际边界 |
| --- | --- | --- |
| `check_quote_xiaowei.py --work /tmp/nice-quote-integrated-r6` | PASS；事务206、Cards193、共享322、sender165、Runtime450、Source29，共1365断言；真实core清理检查过 | 真实生产组件，Android／宿主业务明示替身 |
| `check_quote_xiaowei_session.py --work /tmp/nice-xiaowei-execution-r2/session-checks-r2` | 严格JDK17编译0，93断言PASS | 真实Session／KeyedCallbacks，typed ABI、native队列和destructor为确定性替身 |
| `check_quote_xiaowei_bridge.py --work /tmp/nice-quote-bridge-r4` | 严格JDK17编译0，89断言PASS；localPeak2/sharedPeak4 | 真实Bridge与临时文件；子组件和bounds解码为替身，含child锁外查询回归 |
| `check_quote_xiaowei_download.py --work /tmp/nice-xiaowei-result-r2/download-repo-check-r2` | 严格JDK17编译0，63断言PASS | 真实下载器；具体holder／JNI Java协议的缩减重建替身 |
| `check_quote_xiaowei_store.py --work /tmp/nice-quote-store-checks-r1` | PASS；真实SQLite索引／SQL范围；reader177断言、20轮 | SQLite测试库；Android／WCDB回调替身，不读账户数据 |
| `check_quote_xiaowei_ui.py` | PASS；20轮窗口／decode／关闭及draw握手 | 真实Activity／loader，Android／Compose renderer明示替身，不是像素验收 |
| `check_quote_xiaowei_config.py` | 4/4真实c974/current format3组合PASS | 开关开/关×普通/备份；旧读改存再升级全字段相等，非Android磁盘/Binder验收 |
| `check_quote_xiaowei_admission.py --work /tmp/nice-quote-admission-review-r1` | 准入283、公开安装7断言PASS | 真实manifest／registry／RuntimeFeatures，业务installer与Android/source/sender窄替身 |
| `check_host_admission.py --rows` | PASS；67定义及文档逐行一致 | 真实定义／清单／注册器／绑定；installer替身 |
| `check_project.py` | exit0 | 项目源码边界、全部core、bindings及其关联JVM／SQL检查，非native业务 |
| `check_mention_8080.py --sdk /tmp/nice-quote-sdk-r5 --work /tmp/nice-quote-mention-final` | exit0；196当前Java输入、3180／3220正式manifest全部艾特设置及共享原链通过 | 生产艾特／共享安装器，宿主行／服务／发送为JVM替身；未复用旧源码判通过 |
| 冻结源码完整SDK r5 | exit0；1120输入、80依赖、重复class0、changed=[]；Kotlin／Java均0 | 全core/runtime/script-engine/app，真实SDK/API102/Compose依赖，无生产替身、无旧生产classes复用；[回执](sdk-final.json) |

首个完整SDK r4的Kotlin与Java均编译成功，但期间Bridge/Session发生真实修正，输入哈希检查判FAIL，未冒充当前通过。最终以冻结后的r5为准；编译后调用生产SDK输入检查再次确认1120个成员及哈希全部一致。更早1114输入SDK r3属于前一快照。

保留的失败与修正：旧Runtime已识别命令后失活可回退全文发送的确定性负例已修；SDK早轮Modifier.Companion推断失败已显式声明Modifier；本轮r5组件夹具继承新增installer替身导致source依赖重复/缺失，修夹具后r6通过；项目首轮旧66计数失败，经准确增加8080-only与目录独立断言后全部通过。未弱化生产准入或忽略源码漂移。

## 未验收范围

未执行真实图片生成或发送。JNI Hook在微信ART中的实际运行、R8、Binder跨进程、真实解码／Compose绘制与触摸、账户切换、覆盖安装和至少60分钟同条件性能仍待设备验收。

已知保守失败边界：accepted轮次若永不Bind且无真实rollback，有限身份检查耗尽后报告不可用并保持占额；c3构造在ready前异常且无法取得partial native holder时仍为unknown并保持占额。未知不是成功清理，也不会触发自动重发。它们与正常成功／明确拒绝／真实失败C的可观察回收分别记录。

## 2026-12-17 运行错误与挂起修复

用户提供的运行日志为 `feature.lifecycle.quote_xiaowei: IllegalArgumentException @ com.nice.mm.runtime.host.quotexiaowei.QuoteXiaoweiStore.read:88`。结果读取器只会在已绑定本次 query/trace 后启动，因此这条证据把故障缩小到助手结果存储读取阶段；它与“从未发出请求”不符，但不能证明图片行已成功匹配。用户包的行号与当前工作树不同（本地 `read()` 从第 105 行开始），不能按行号直接映射。上一轮曾据此推断 `SQLiteDatabase.setMaxSqlCacheSize(0)` 非法并移除；复核 Android API 合同后，文档只规定上限不超过 100，并未支持该推断，故已恢复原调用。该 `IllegalArgumentException` 的具体来源仍未确定，不能把移除该调用当作根因修复。

此前任一 `PROCESSING` 状态都会取消 Activity 的连接 timeout，之后没有处理 deadline；Session未绑定key、未收到query报告、结果行未命中或下载回调不返回均可无限等待。Activity现对准备／处理阶段只启动一次 5 分钟总等待，超时关闭本次操作且不重发。Runtime/Bridge另把固定阶段文案回传到弹窗：提交请求、等待助手回执、等待结果图片、下载并校验结果；不包含 prompt、图片、账号或会话标识，同状态进度不重置总时限。

阶段提示与处理超时修复基于源码；SQLite异常仍需用更新版本设备日志定位。当前不宣称真实微信设备已成功回图。无新增Hook、线程、任务槽、租约、缓存或预算变化。

### 本轮本地验证

- `python3 -B scripts/check_quote_xiaowei_ui.py`：通过。Activity/Kotlin 与 Android 替身编译运行；同一处理中 revision 的阶段文案可更新，固定 5 分钟 watchdog 到期后转为 FAILED、发送一次 CLOSE，未发送图片。
- `python3 -B scripts/check_quote_xiaowei_store.py --work /tmp/nice-xiaowei-r4-store-lead-02`：通过，177 项；核对实际 SQLite 查询身份过滤和生产 Store/关闭清理，SQLiteDatabase 行为使用替身。
- `python3 -B scripts/check_quote_xiaowei_bridge.py --work /tmp/nice-xiaowei-r4-bridge-lead-02`：通过，121 项；Bridge 与 Store/下载/Session 为明确替身，桥接/文件生产代码运行，峰值 Bridge+Store 2、共享交接 4。
- `python3 -B scripts/check_quote_xiaowei.py --work /tmp/nice-xiaowei-r4-full-lead-02`：通过；命令事务206、卡片193、引用共享322、图片发送165、生产Runtime495、图片来源50，另含项目生命周期／配置回归。JNI、微信服务端、真实数据库和 UI 使用替身。
- 首次 Bridge 回归因为旧夹具拒绝所有进度事件而失败；随后将其改为记录并断言固定阶段顺序，重跑通过。首次 UI watchdog 回归的主线程队列期望不符合同步状态交付，修正夹具后重跑通过。两个失败均保留为夹具/测试时序修正，没有据此改动生产语义。

以上均不等于 Android/R8 或微信 ART/真实内置助手回图验收。用户日志给出的 Store.read `IllegalArgumentException` 具体来源仍待设备复测；当前补充阶段状态用于区分提交、回执、结果读取和下载阶段。
