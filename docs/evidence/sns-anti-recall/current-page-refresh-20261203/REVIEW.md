# 1.0.137同版本朋友圈当前页刷新提示修复

> 当前状态：`dd97c09` 与 `5504da7` 均已被用户实机判为失败。`5504da7` 已确认完整重启微信；媒体有配文的动态当前页刷新无提示，滑出再滑回或重进朋友圈才出现。最新原生门控修复与验证见[可见配文续修](VISIBLE_CAPTION_CONTINUATION.md)。下文是前两轮的源码／本地验证快照，不能视为当前设备已修复；旧资源及编译数字只对应各自轮次。

基准 `dev@9859149a5f2bcce6a10138d339f1bebc1786f881`。用户要求好友删除已缓存动态后，停留朋友圈页下拉刷新即可保留并显示配置提示，不再依赖退页重进；评论沿用已实机确认正常的实现。本轮按用户授权完成源码修复、针对性验证与统一中文提交推送，版本保持 **1.0.137／146**。未运行Gradle／构建APK、未操作手机或微信、未追踪CI，未修改pl。

## 已核实的缺口与修法

1. **主时间线混合来源位漏核验。** 非空首页响应经 `l3.K → w5.h(source=2)`，本地缺项清除bit2后既可2→0，也可3→1、130→128。旧Y4入口仅接受source0，后两类漏入该核验路径。现于source2刷新作用域内，支持类型、ID一致且bit2已清的行在Y4成功、外层刷新成功后交给现有详情核验。作用域外清位、仍带bit2及失败刷新不借此送检；source0原有显示规则保持。混合位本身不生成配置提示，不把source1／128直接当删除。
2. **已保存提示被详情请求状态挡住发布。** 空首页的原生清位不经Y4；旧 `l3.after` 只调用受冷却／准入限制的详情核验。现对成功首页响应中缺失的最近登记ID，独立提交一次只读保留发布，再沿原路径核验。后台重新读取当前正文，仅正文以当前配置文案、或 `[已不可见，缓存保留] 当前配置文案` 开头时，才发布原生Improve UPDATE。冷却、等待、新准入均不挡住已保存提示；不追加CAS、延时刷新或网络等待。
3. **环形记录物理顺序占用核验额度。** 原64ID环从数组0开始扫描，回绕后较早槽位先占每60秒32ID额度。现由 `viewedNext-1` 倒序读取现有环，优先最新登记ID，不新增常驻数组、缓存或额度。重复阅读已登记ID仍不改变次序，并非LRU或当前可见行优先。
4. **满槽只读重发挤掉真实状态。** 独立审查发现，一次64ID重发可占满既有待办槽，另一ID的真实删除／可用性判定会被原拒绝分支丢弃。已用阻塞worker实际复现；现在仅当满64且新任务为真实状态更新时，退让一个待办只读发布。没有可退让项时仍按原上限拒绝，当前执行项、同ID合并和所有权规则保持。

生产修改限于 [SnsAntiRecallFeature](../../../../runtime/src/main/java/com/nice/mm/runtime/features/sns/SnsAntiRecallFeature.java)、[SnsDetailChecks](../../../../runtime/src/main/java/com/nice/mm/runtime/host/sns/SnsDetailChecks.java)、[SnsDeletedPosts](../../../../runtime/src/main/java/com/nice/mm/runtime/features/sns/SnsDeletedPosts.java) 与 [FeatureDefinitions](../../../../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java)。评论生产处理、核心SQL改写、[SnsMomentHints](../../../../runtime/src/main/java/com/nice/mm/runtime/features/sns/SnsMomentHints.java) 和 [SnsImproveUpdates](../../../../runtime/src/main/java/com/nice/mm/runtime/host/sns/SnsImproveUpdates.java) 没有本轮改动。当前页交错窗口续修另见 [续修记录](RELOAD_CONTINUATION.md)。

删除仍以自有详情请求成功、响应ID匹配且DeleteFlag=1判定；不可访问调用原生 `q2.I`，成功恢复可访问时撤销可逆状态。传输失败、外部／迟到／错误ID响应、列表缺项或来源位清除不推断删除。source0同步前缀仍是既有缓存显示偏好，不是服务端删除证明。

## 原生依据与撤回的假设

解码目录为 `/storage/emulated/0/Download/wechat8078_decoded/`；以下是本轮实际读取的方法体，行号对应该目录的 `.locals` 版本，不混用旧摘录标签。

| 依据 | 方法与关键位置 | 对本轮的约束 |
| --- | --- | --- |
| [l3](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/com/tencent/mm/plugin/sns/model/l3.smali>) | 构造154–176；首页空／非空处理2543–2766；K2790–2805 | 首页e=true且m=2；空页走q5，非空走w5.h |
| [w5](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/com/tencent/mm/plugin/sns/model/w5.smali>) | h849–857、1289–1368、1500–1560；o2278–2342 | 空列表不遍历；source2按时间线范围查询，缺项清位后Y4；NoChange可仍保留于返回ID集合 |
| [f2](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/com/tencent/mm/plugin/sns/storage/f2.smali>) | Y43080–3140；g53320–3353；q53705–3722；r53725–3772 | Y4包含convertTo、p2.q及bookkeeping；q5／r5经g5调用p2.A直接SQL清bit2，不经Y4 |
| [bj4.e](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/bj4/e.smali>) | k1259–1402、l1404–1495 | bookkeeping是SnsStarSnsInfoStorage，不能认定其把原正文覆盖回主时间线 |
| [lk4.g](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/lk4/g.smali>) 与 [MvvmStorage](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/com/tencent/mm/sdk/storage/mvvm/MvvmStorage.smali>) | Z72873–2906、P7225–261、X72802–2836；K7522–660 | UPDATE经当前数据库重新读模型后发布，不只是更改detached行 |
| [tf5.b](</storage/emulated/0/Download/wechat8078_decoded/smali_classes8/tf5/b.smali>) 与 [ImproveDataUIC](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/com/tencent/mm/plugin/sns/ui/improve/component/data/ImproveDataUIC.smali>) | 枚举23–64；UPDATE分支503–600 | d确为UPDATE；页面消费者建立新模型后交给MvvmList.G |

后续rowid匹配、内容diff及经典行重绑沿用[上一轮已核查证据](../../sns-forward-refresh-20261203/REVIEW.md#已核实的原生链与修复)，不冒称本轮重读了所有消费者。APK／classes6指纹沿用[原生审查](../NATIVE_REVIEW.md)与[原始审查](../REVIEW.md)的3180记录，本轮没有重新哈希APK／DEX或逐字节核对解码全树。

本轮没有支持“外层刷新事务未提交”“星标bookkeeping覆盖主时间线”“tf5.b.d不是UPDATE”或“loadId／listVersion必然丢事件”的证据，故不增加猜测性UI Hook、重置懒缓存、全页重载或主线程SQL。

## 验证与失败记录

最终定向运行：`python3 /tmp/nice-sns-targeted-baseline-ofzn3z90/verify_final.py`。最终编译及测试原目录 `/tmp/nice-sns-final-scoped-l6dplauw/`；随本次提交保留 [完整返回码与输入记录](validation.json) 和 [SNS命令日志](sns.log)。

| 检查 | 结果 | 证明范围 |
| --- | --- | --- |
| 精确HEAD三项旧行为对照 | 三项各退出1，均为指定AssertionError | source3→1／130→128漏核验、冷却期漏发布、环形最新登记顺序错误 |
| 当前三项对应回归 | 各退出0 | 同夹具修复路径实际运行；不把旧用例首个失败之后的未执行断言记作旧版失败 |
| 当前七套默认SNS suite | 7／7退出0 | Install、Sharing、Refresh、Replacement、Improve、Startup、Write；含三后端与十查询共享、双向20轮启停、评论回填、失败回滚／取消／迟到、账号数据库与CAS隔离 |
| 满槽重发对照 | 中间生产退出1，最终Write默认套件通过 | 阻塞一个DB读取，实际l3刷新64个未标记ID，再接收另一ID动作11；目标可见提示、恰2CAS／2发布，未确认内容不误标，详情并发2 |
| 已保存两种状态重发 | 当前Refresh定向及默认均通过 | 实际DeleteFlag／q2.I建状态后，在冷却、61秒到期、新请求等待、关闭重装空recent四阶段核对可见模型正文；重发不增加原唯一CAS |
| 当前项目规则／核心关联检查 | 退出0；[项目日志](project.log) | 当前生产树、核心设置／备份／生命周期及项目既有入口关联检查；非APK／ART／实机测试 |

编译范围为核心 `SnsRecallSql` 加六个runtime SNS类，HEAD与当前分别新编译；其余SDK产物复用 `/tmp/nice-realtail-pat-final3-20261202/sdk`，基础runtime测试复用 `/tmp/nice-sns-targeted-baseline-ofzn3z90/runtime-tests`，SNS协议／存储／MVVM替身及全部SNS fixture重新编译。**不是全SDK或Compose新鲜编译**；没有修改SDK stamp以绕过复用检查。完整记录含七个生产输入与11个夹具输入，最终前后相同。

保留以下中间失败的真实性：

- 首次旧12月2日SDK依赖的Sharing运行因旧核心SQL不支持T7失败，随后把精确HEAD／当前核心SQL均加入各自定向编译，不修改生产断言。日志原目录 `/tmp/nice-sns-final-scoped-e3g7a41c/`。
- 扩展回归时曾修正fixture的byte[]／String输入类型及写库先于发布的等待时序；均为夹具问题，未当作生产缺陷。
- 中间只读发布曾错误受missing准入返回值门控、且只识别直接配置前缀；独立审查后分别修为无条件提交只读发布及接受可逆前缀。最终测试明确覆盖等待、新准入和不可访问状态。
- [满槽失败日志](queue-priority-intermediate.log)来自 `/tmp/nice-sns-queue-priority-0quqtafs/`，基于已编译中间生产快照07wg4njy。它不是HEAD缺陷对照；最终生产优先级修复及同用例已通过。
- [最终前一轮日志](pre-final-failure.log)在Improve恢复可访问用例失败：新只读发布可能成为第2个事件，旧fixture按posted==2过早检查。现等待实际恢复后的可见正文，并保留恰两次CAS断言；没有通过放宽正文期望掩盖问题。该失败轮不计最终通过。

## 生命周期、共存与资源

沿用 `FeatureContext` 的安装、失效、任务提交及关闭清理。当前页面重发只携带ID，后台重读存储；账号／存储／MVVM数据库身份变化、关闭旧代、原生更新正文与CAS失败仍有原守卫。无新Hook、线程、轮询、设置、磁盘索引或持久缓存。四个原协作代理分别核查刷新／MVVM、原生证据、测试与SDK定向编译、资源／环境；另由独立只读复核发现并闭合请求门控、不可访问前缀及满队列问题。

本轮续修新增一个受管理成功观察，因此 SNS 声明为 `FeatureBudget(10,31,2,0,2,128,32768,0,4,0)`；阅读64、详情recent32／60秒、waiting32、在途2、超时15秒、发布pending64、任务槽2、刷新两集合各32及session32保持。最坏动态、评论、旧版强制配置与worker在途组合按当前 ResourceScope 为23个modify＋4个after＋2个业务owned＋2个cache owner＋1个TaskOwner＝32个session slot，正好达到原resourceLimit=32，不增加全局容量。续修只取现有登记ID，不新增常驻数组、缓存或任务。

最终项目命令为 `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_project.py`，退出0。当前50功能声明：修改447、通用句柄1212、owned481、观察32、任务174、缓存22455条／659587072 B、能力60、after243、scoped6、sessionObjects1490；全局字节上限659619840 B，余32768 B，与续修前缓存上限相同。这些是准入声明，不是设备RAM实测。

共享数据库适配器和消费者顺序未变；最终Sharing覆盖SNS与防撤回／自动红包／置顶分组的三后端写共享、十查询签名、两个安装及关闭顺序各20轮、单方关闭及失败清理；未扩大为全功能排列组合或实际微信业务验收。

## 实机边界与交付

本地MVVM替身仅模拟读库→主线程队列→独立可见模型替换，不包含完整ImproveDataUIC／MvvmList生命周期、匹配、diff或像素绘制；未取得普通好友删除的l3／q2原始回包、Hook命中或现场DB／观察者轨迹。故已修复以上可达源码缺口，不能认定唯一解释用户设备现象，也不保证任意缓存动态立即命中核验。

覆盖仍限64个最近登记ID；重复浏览已有ID不刷新优先级；仍在响应ID集合中的NoChange不触发缺项核验。真实普通好友删除服务端响应、Android／R8、ART、当前页像素及至少60分钟同条件性能待用户验收。用户已确认的评论行为不转记为本轮动态验收。

固定源码清单①原生定位、②实现及回归、③最终本地验证与审查完成；④以包含本记录的统一中文提交、成功推送dev、实际远端同SHA及干净工作区闭环。提交前已联网核对origin/dev等于基准9859149，不需拉取或整合。本轮不跟踪推送后的CI；实际提交及远端核验结果在最终交付回执登记。
