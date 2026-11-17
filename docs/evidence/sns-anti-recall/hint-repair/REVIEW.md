> **1.0.75更正：** 下文是1.0.73历史快照。第1项将原生`q2.I`错读为OR表达式，对“服务端拒绝且reason=0”的解释及对应旧测试预期无效。真实控制流返回`!((errType!=0 || errCode!=0) && reason==0) && (object==null || object.Id==0)`；错误且reason=0时返回false。生产直接调用原生方法，未复制该错误公式。现测试及证据见[更正审查](../startup-repair/REVIEW.md)，本文件原结论和日志保留用于追溯，不作为当前原生语义证明。

# Nice 1.0.73（82）朋友圈与评论缓存提示修复

基准：`dev`，`72f1ca819fabdd9235ade597033bbae85887941c`，开始工作区干净，联网远端 `dev` 同哈希。用户反馈：小号发布朋友圈并自评，本项目号已查看和缓存，小号删除动态或评论后，自定义提示没有显示。用户授权核查、修复、完成检查后统一中文提交推送；不运行 Gradle、不构建本地 APK、不操作手机、不追踪 CI，pl 只读。

## 可证实的漏处理

1. `SnsDetailChecks` 旧代码只处理成功详情与 `errType=4 && CanNotSeeReason!=0` 的错误分支。用户提供的微信 `q2.I(int,int)` 则返回 `((errType!=0 || errCode!=0) && reason==0) || object==null || object.Id==0`。原生详情页、浏览页和消息页调用此方法决定不可访问。旧代码在“服务端拒绝且 reason=0”时不更新缓存提示。**静态方法体证明分支不一致，不证明用户那一次请求实际返回了哪个错误码。**
2. 普通刷新由 `w5.h → w5.o → setAttrBuf` 替换动态属性，单条详情由 `q2.onGYNetEnd → w5.p → w5.q → w5.o` 替换。旧评论 codec 只在同步动作9、成功操作4或节点 `s=1` 时标注；普通替换恢复缺失评论时只追加内容，不附任何文案。因此即使缓存保留成功，普通刷新也没有提示路径。
3. 旧动态 worker 的不可访问状态只写固定 `[已不可见，缓存保留]`，未组合用户自定义文字。原生没有保证普通好友删除必有 `DeleteFlag=1`，不能要求每次先收到该字段才能让自定义文字出现。

源码证据来自用户指定 `/storage/emulated/0/Download/wechat8078_decoded/`；已将相关文件复制至 `/tmp/nice-sns-native-current` 做定向只读核查。源路径与 SHA256 见 [native-inputs.json](native-inputs.json)，声明与方法体锚点见 [native-contracts.txt](native-contracts.txt)。没有把旧文档替代本轮源码核查，也不将静态目录等同运行中补丁或真实网络回包。

## 原生定位

下列行号以用户目录为准：

| 文件 | 位置 | 已核实语义 |
| --- | --- | --- |
| `smali_classes3/com/tencent/mm/plugin/sns/model/q2.smali` | 296–389 | `public I(II)Z` 原生不可访问真值表 |
| 同上 | 453–604 | 先成功写入详情，再通知原生队列；失败只交错误回执 |
| `smali_classes6/com/tencent/mm/plugin/sns/ui/SnsCommentDetailUI.smali` | 14797–14852 | 原生详情页调用 `q2.I` 决定不可访问布局 |
| `smali_classes6/com/tencent/mm/plugin/sns/ui/yf.smali` | 53–85 | 原生浏览页调用相同方法 |
| `smali_classes6/com/tencent/mm/plugin/sns/ui/SnsMsgUI.smali` | 4219–4253 | 原生消息页调用相同方法 |
| `smali_classes6/com/tencent/mm/plugin/sns/model/w5.smali` | 2172、2278、2479、2488 | 静态 `o(SnsInfo,SnsObject,String,int):long`；跳过 NoChange，预处理后 setAttrBuf |
| 同上 | 2959–3014 | 单条详情替换经 p/q 委派到 o |
| `smali_classes6/com/tencent/mm/plugin/sns/model/f3.smali` | 1595–1782 | 评论同步动作9按作者和ID处理，删除或置 s=1 后 setAttrBuf |
| `smali_classes6/com/tencent/mm/protocal/protobuf/TimeLineObject.smali` | 686、726–730 | ContentDesc 为 protobuf tag5，原正文写入字段正确 |
| `smali_classes6/com/tencent/mm/plugin/sns/storage/SnsInfo.smali` | 4983、5025、5643 | 属性、正文和原生内容缓存维护入口 |

## 最终行为与证据边界

- 模块自有详情请求调用实际原生 `q2.I(int,int)`；只在成功或服务端回包中采纳不可访问结论，保留请求身份、动态ID、账户代际校验。网络、取消和本地错误不标注。没有复制一组猜测的业务错误码。
- 明确动作11或匹配的 DeleteFlag=1：直接使用配置文案。仅原生判为不可访问：显示 **`[已不可见，缓存保留] 自定义文案 原正文`**；可访问恢复后去除两段可逆提示。用户文字不被解释为删除证明，固定状态仍保留事实边界。
- 评论新增原生 `w5.o` 同步作用域，只允许同一接收行对象的 setAttrBuf 借用，嵌套和异常用 finally 恢复。NoChange=0 且两项评论计数与返回列表相符时，对缺失的有效缓存评论显示 **`[当前未返回，缓存保留] 自定义文案 原评论`**。这些字段仅作一致性门控，**不宣称能证明服务端完整性或删除原因**。局部快照、非原生 setter、错误身份和本地非确认ID不生成新提示。
- 评论重新出现在原生返回列表时撤销可逆提示且不重复；收到明确删除动作或墓碑后转为直接自定义文案，后续缺项刷新不会把确认状态降回中性状态。
- 正文仍由有界后台任务仅比较更新 content 列，不回写整行；原有评论、点赞、来源字段及并发刷新保护保持。没有增加磁盘索引、轮询、网络请求上限或线程。

上述修复解决的是已核实的提示路径缺口。没有本次服务端回包、ART 执行或新版用户确认，不能宣称已精准重放用户实机那一次操作，也不能把本地回归称为新版实机成功。

## Hook、所有权、资源与关联影响

新增唯一物理目标：微信8.0.78／3180主进程、Application实际加载器，`static com.tencent.mm.plugin.sns.model.w5.o(SnsInfo,SnsObject,String,int):long`，通过 `FeatureContext.modify` 同步包围。参数与返回值透传、宿主恰好一次、宿主异常原样传播；不在该 Hook 中查数据库或提交新任务。运行时业务及共享注册器搜索未见其他所有者占此目标。

`q2.I(II)Z` 只保存初始化解析的方法并调用，未新增其 Hook。`setAttrBuf`、`w5.h`、`q2.onGYNetEnd`、SnsInfo getTimeLine 与三后端查询／写共享沿用现有管理入口。修改目标9→10、通用句柄28→29，session上限仍32；正常最大全开（含旧主页）直接修改10＋共享查询10＋共享写3＋after2＋转交2＝27通用句柄，声明余量2。任务2、owned2、缓存128条／32KiB、请求2并发／32ID每60秒／15秒超时全部不变。

三条依赖链：

1. 原生 w5 替换、评论同步和详情共享 setAttrBuf，须检查嵌套／同ID不同对象、NoChange、局部写、关闭迟到与宿主异常。
2. 动态查询／写与置顶分组、聊天防撤回、自动红包共用专用数据库适配器；适配器顺序、白名单和一次宿主语义未扩展。按三后端及两种启停顺序回归。
3. 详情使用原生队列，关闭仍只取消本所有者场景，原有额度／超时／取消失败保留与重试回归；资源分区变化覆盖 RuntimeHookChecks 既有直接消费者与项目资源计划检查。N转发读取 getTimeLine，返回对象和参数不改动；未改其发送、菜单和媒体逻辑。

## 验证与交付

旧基准生产源码在新增缺口回归中真实失败，见 [baseline.json](baseline.json)、[old-refresh.log](old-refresh.log)、[old-comment.log](old-comment.log)。生产原始安装器／codec／worker／RuntimeServices 均真实使用；Android、原生方法体和protobuf transport为明确JVM替身。旧断言证明缺提示，最终中性状态语义在边界审查中进一步收窄；未把替身的假设回包当真实网络证据。

最终五组检查5/5退出0，1034项生产／验证输入在检查前后SHA256一致；提交前再次核对一致。最终命令、退出码及耗时记录于 [validation.json](validation.json)，生产／验证输入冻结于 [input-sha256.json](input-sha256.json)。检查覆盖：原生访问真值表、动态与评论两种自定义文案、未返回／恢复／确认升级／重复、局部／NoChange／本地ID／错ID、嵌套同对象及其他行隔离、明确新增Hook安装失败回滚、评论／动态／同开各20启停、带在途详情20启停、三后端共享两序与额度／卸载失败重试、既有直接消费者、项目设置备份及静态规范。

固定清单：①原生与旧基准定位、②修复和资源闭环、③最终允许检查已完成3/4；④统一中文提交推送、实际远端dev同哈希、干净工作区及提交树输入复核后计源码4/4。第④项必须以实际 Git 结果闭环；新版实机两项仍0/2，Android/R8、ART、真实服务器响应与60分钟性能／内存待验收。未运行Gradle/APK、不操作手机、不追踪CI。

本轮只改业务引用的宿主反射方法，不新增需要按模块名字反射的类；现有API102入口及R8规则无需扩展。`apktool.yml`版本为3180／8.0.78，与安装版本门控一致。R8本身未运行，不能将规则审查等同构建成功。
